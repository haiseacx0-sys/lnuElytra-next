//! Windows 前端的本地子进程。只通过重定向的标准输入输出通信，不监听网络端口。
use lnu_elytra::{Client, Course, Error};
use serde_json::{Value, json};
use std::io::{self, BufRead, IsTerminal, Write};
use tokio::time::{Duration, timeout};

#[derive(Default)]
struct Session {
    client: Client,
    authenticated: bool,
    initialized: bool,
    course: Option<Course>,
}

impl Session {
    // Only the parent process chooses the login method. The IPC payload cannot supply a host.
    async fn campus_login(&mut self, arg: &str, client: Client) -> Result<Value, Error> {
        *self = Self {
            client,
            ..Self::default()
        };
        let [user, password]: [String; 2] =
            serde_json::from_str(arg).map_err(|_| Error::LoginFailed)?;
        if user.trim().is_empty() || password.is_empty() {
            return Err(Error::LoginFailed);
        }
        let account = self.client.login(user.trim(), &password).await?;
        self.authenticated = true;
        Ok(json!({"user": account}))
    }

    async fn handle(&mut self, command: &str) -> Result<Value, Error> {
        let (action, arg) = command.split_once(' ').unwrap_or((command, ""));
        match action {
            "campus" => self.campus_login(arg, Client::new()).await,
            "login" => {
                *self = Self::default();
                let account = self.client.login_csvpn(arg).await?;
                self.authenticated = true;
                Ok(json!({"user": account}))
            }
            _ if !self.authenticated => Err(Error::LoginFailed),
            "search" if !arg.trim().is_empty() => {
                self.course = None;
                if !self.initialized {
                    self.client.init().await?;
                    self.initialized = true;
                }
                let course = self.client.fetch_courses(arg.trim()).await?;
                let rows: Vec<_> = course
                    .jxb
                    .iter()
                    .map(|j| {
                        json!({
                            "teacher": j.jsxx, "time": j.sksj, "id": j.jxb_id,
                        })
                    })
                    .collect();
                let response = json!({"course": course.kch_id, "rows": rows});
                self.course = Some(course);
                Ok(response)
            }
            "select" => {
                // 一次查询至多提交一次。班级执行 ID 只从本次查询结果取得。
                let course = self.course.take().ok_or(Error::JxbNotFound("search"))?;
                let row = arg
                    .parse::<usize>()
                    .ok()
                    .and_then(|n| course.jxb.get(n))
                    .filter(|j| !j.do_id.trim().is_empty() && !course.kch_id.trim().is_empty())
                    .ok_or(Error::JxbNotFound("index"))?;
                let reply = self
                    .client
                    .select_course(&course.kch_id, &row.do_id)
                    .await?;
                Ok(json!({"success": reply.is_success(), "message": reply.msg.unwrap_or_default()}))
            }
            _ => Ok(json!({"error": "请输入教学班或课程号。"})),
        }
    }

    async fn respond(&mut self, command: &str) -> Value {
        let direct = command.starts_with("campus ");
        let submit = command.starts_with("select ");
        let result = match timeout(Duration::from_secs(50), self.handle(command)).await {
            Ok(result) => result,
            Err(_) => {
                self.course = None;
                return if submit {
                    json!({"error": "提交超时，请先在学校系统核对已选课程，避免重复提交。"})
                } else {
                    json!({"error": "请求超时。请检查网络，校外请使用 WebVPN 登录。"})
                };
            }
        };
        match result {
            Ok(data) => data,
            Err(Error::LoginFailed | Error::InvalidVpnTicket) => {
                *self = Self::default();
                let message = if direct {
                    "正方登录未成功，请检查学号和教务密码。若需网页验证，请改用 WebVPN。"
                } else if command.starts_with("login ") {
                    "未取得教务登录状态。请完成学校认证，并在门户中打开教务系统后重试。"
                } else if submit {
                    "登录已失效。请重新登录并核对已选课程后再继续。"
                } else {
                    "登录已失效，请重新选择登录方式。"
                };
                json!({"expired": true, "error": message})
            }
            Err(Error::NotyetStarted) => {
                json!({"error": "当前未找到选课批次。请核对开放时间，再点击查询。"})
            }
            Err(Error::JxbNotFound(_)) => {
                json!({"error": "没有匹配的教学班，请核对课程号或完整教学班后重新查询。"})
            }
            Err(_) if submit => {
                json!({"error": "未收到明确的选课结果。请先在教务系统核对已选课程，避免重复提交。"})
            }
            Err(Error::Reqwest(e)) if e.is_timeout() || e.is_connect() => {
                json!({"error": "无法连接学校服务器，请检查网络。校外请使用 WebVPN。"})
            }
            Err(_) if direct => {
                json!({"error":"无法读取正方登录页。请确认已连接校园网，或使用 WebVPN 登录。"})
            }
            Err(_) => {
                json!({"error": "无法读取教务响应，请检查登录状态和教务系统是否可用。"})
            }
        }
    }
}

#[tokio::main]
async fn main() -> io::Result<()> {
    if io::stdin().is_terminal() || io::stdout().is_terminal() {
        eprintln!("请打开 lnuElytra.exe。");
        return Ok(());
    }
    let mut session = Session::default();
    for line in io::stdin().lock().lines() {
        let response = session.respond(&line?).await;
        writeln!(io::stdout(), "{response}")?;
        io::stdout().flush()?;
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[tokio::test]
    async fn sso_query_and_submit_only_the_confirmed_row() {
        use axum::{
            Form, Json, Router,
            http::HeaderMap,
            routing::{get, post},
        };
        use lnu_elytra::{csvpn_converter, def};
        use std::collections::HashMap;
        type Fields = HashMap<String, String>;

        let app = Router::new()
            .route(
                "/xtgl/login_slogin.html",
                get(|| async {
                    r#"<input id="csrftoken" value="mock-csrf"><input type="hidden" name="mmsfjm" value="0">"#
                }).post(|Form(f): Form<Fields>| async move {
                    assert_eq!(f["csrftoken"], "mock-csrf");
                    assert_eq!(f["yhm"], "student");
                    assert_eq!(f["mm"], "mock 密码 & +");
                    ([("Set-Cookie", "mock_session=example; Path=/")],
                     r#"<input id="sessionUserKey" value="student">"#)
                }),
            )
            .route(
                "/sso/jziotlogin",
                get(|headers: HeaderMap| async move {
                    assert_eq!(headers["cookie"], "mock_session=example");
                    r#"<input id="sessionUserKey" value="user">"#
                }),
            )
            .route(
                "/xsxk/zzxkyzb_cxZzxkYzbIndex.html",
                get(|| async { r#"<input type="hidden" name="firstXkkzId" value="batch1">"# }),
            )
            .route(
                "/xsxk/zzxkyzb_cxZzxkYzbDisplay.html",
                post(|Form(f): Form<Fields>| async move {
                    assert_eq!(f["xkkz_id"], "batch1");
                    r#"<input type="hidden" name="njdm_id" value="2025">"#
                }),
            )
            .route(
                "/xsxk/zzxkyzb_cxZzxkYzbPartDisplay.html",
                post(|Form(f): Form<Fields>| async move {
                    assert_eq!(f["filter_list[0]"], "test-01");
                    Json(json!({"tmpList":[{"kch_id":"c1"}]}))
                }),
            )
            .route(
                "/xsxk/zzxkyzbjk_cxJxbWithKchZzxkYzb.html",
                post(|Form(f): Form<Fields>| async move {
                    assert_eq!(f["kch_id"], "c1");
                    Json(json!([
                        {"jxb_id":"j1","do_jxb_id":"d1","jsxx":"A","sksj":"周一"},
                        {"jxb_id":"j2","do_jxb_id":"d2","jsxx":"B","sksj":"周二"}
                    ]))
                }),
            )
            .route(
                "/xsxk/zzxkyzb_xkBcZyZzxkYzb.html",
                post(|headers: HeaderMap, Form(f): Form<Fields>| async move {
                    assert_eq!(headers["cookie"], "mock_session=example");
                    assert_eq!(f["kch_id"], "c1");
                    assert_eq!(f["jxb_ids"], "d2");
                    assert_eq!(f["njdm_id"], "2025");
                    Json(json!({"flag":"1"}))
                }),
            );

        let listener = tokio::net::TcpListener::bind("127.0.0.1:0").await.unwrap();
        let addr = listener.local_addr().unwrap();
        let base = csvpn_converter(def::JW_BASE.parse().unwrap()).unwrap();
        let prefix = base.path().trim_end_matches('/');
        let router = app.clone().nest(prefix, app);
        let server = tokio::spawn(async move { axum::serve(listener, router).await.unwrap() });

        // 只使用回环地址和模拟会话，保留真实网关的路径前缀。
        let mut client = Client::new_with_base(format!("http://{addr}{prefix}/").parse().unwrap());
        client
            .insert_cookie("mock_session=example; Path=/")
            .unwrap();
        assert_eq!(client.jziotlogin().await.unwrap(), "user");
        let mut session = Session {
            client,
            authenticated: true,
            initialized: false,
            course: None,
        };
        let result = session.respond("search test-01").await;
        assert_eq!(result["rows"][1]["time"], "周二");
        assert_eq!(session.respond("select 1").await["success"], true);
        assert!(session.respond("select 1").await["error"].is_string());
        // Switching methods must discard old selections, cookies and initialization data.
        session.respond("search test-01").await;
        let direct = Client::new_with_base(format!("http://{addr}/").parse().unwrap());
        let account = session
            .campus_login(r#"["student","mock 密码 & +"]"#, direct)
            .await
            .unwrap();
        assert_eq!(account["user"], "student");
        assert!(!session.initialized);
        assert!(session.respond("select 1").await["error"].is_string());
        let result = session.respond("search test-01").await;
        assert_eq!(result["rows"][1]["teacher"], "B");
        assert_eq!(session.respond("select 1").await["success"], true);
        assert!(session.respond("select 1").await["error"].is_string());
        server.abort();
    }

    #[tokio::test]
    async fn invalid_campus_input_cannot_reuse_a_session_or_echo_secrets() {
        let mut session = Session {
            authenticated: true,
            initialized: true,
            ..Session::default()
        };
        let result = session.respond(r#"campus ["","hidden-test-value"]"#).await;
        assert_eq!(result["expired"], true);
        assert!(!result.to_string().contains("hidden-test-value"));
        assert!(!session.authenticated && !session.initialized);
        assert!(session.respond("campus broken").await["error"].is_string());
        assert_eq!(session.respond("search 1").await["expired"], true);
    }

    #[tokio::test]
    async fn reject_out_of_order_and_invalid_rows() {
        let mut session = Session::default();
        assert_eq!(session.respond("select 0").await["expired"], true);
        assert_eq!(session.respond("login ").await["expired"], true);
        session.authenticated = true;
        session.course = Some(Course {
            kch_id: "course".into(),
            xkkz_id: "batch".into(),
            jxb: vec![],
        });
        assert!(session.respond("select 9").await["error"].is_string());
        assert!(session.course.is_none());
        assert!(session.respond("select 0").await["error"].is_string());
    }
}
