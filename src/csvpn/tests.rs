use super::*;
use crate::utils::{ToHtml, ToJson};
use reqwest::ResponseBuilderExt;

fn response(path: &str, status: u16, body: &'static str) -> Response {
    http::Response::builder()
        .url(Url::parse(def::CSVPN_BASE).unwrap().join(path).unwrap())
        .status(status)
        .body(body)
        .unwrap()
        .into()
}

#[test]
fn direct_access_is_unchanged() {
    let direct = Client::new().request_url(def::LOGIN_URL).unwrap();
    assert_eq!(
        direct.as_str(),
        "http://jw.lingnan.edu.cn/xtgl/login_slogin.html"
    );
    assert!(!is_gateway(
        &Url::parse("https://csvpn.lingnan.edu.cn.invalid/").unwrap()
    ));
    assert!(!is_gateway(
        &Url::parse("http://csvpn.lingnan.edu.cn/").unwrap()
    ));
}

#[cfg(feature = "converter")]
#[test]
fn all_endpoints_use_the_same_gateway_once() {
    let root = Client::new_with_base(Url::parse(def::CSVPN_BASE).unwrap());
    let login =
        Client::new().set_base(Url::parse("https://csvpn.lingnan.edu.cn/login?next=/").unwrap());
    let legacy = Client::new().set_converter(crate::csvpn_converter);
    for endpoint in [
        def::JZIOTLOGIN_URL,
        def::LOGIN_URL,
        def::PUBLIC_KEY_URL,
        def::SELECT_COURSE_HTML_URL,
        def::SELECT_COURSE_DISPLAY_URL,
        def::SELECT_COURSE_PART_DISPLAY_URL,
        def::SELECT_COURSE_QUERY_DO_WITH_COURSE_ID_URL,
        def::SELECT_COURSE_URL,
    ] {
        let url = root.request_url(endpoint).unwrap();
        assert!(is_gateway(&url));
        assert!(url.path().starts_with("/http/"));
        assert_eq!(url, login.request_url(endpoint).unwrap());
        assert_eq!(url, legacy.request_url(endpoint).unwrap());
        assert_eq!(url, crate::csvpn_converter(url.clone()).unwrap());
        assert!(url.as_str().ends_with(endpoint));
    }
}

#[cfg(feature = "csvpn")]
#[test]
fn ticket_is_only_sent_to_the_secure_portal() {
    for bad in ["", "  ", "x; Path=/", "x\r\nX: y", "x\n", def::CSVPN_TICKET] {
        assert!(matches!(
            Client::with_csvpn_ticket(bad),
            Err(Error::InvalidVpnTicket)
        ));
    }
    let vpn = Client::with_csvpn_ticket("sample=value==").unwrap();
    let store = vpn.cookie_store.read().unwrap();
    for path in [def::JZIOTLOGIN_URL, def::SELECT_COURSE_URL] {
        let url = vpn.request_url(path).unwrap();
        assert_eq!(
            store.get_request_values(&url).next(),
            Some((def::CSVPN_TICKET, "sample=value=="))
        );
    }
    for site in [
        def::JW_BASE,
        "http://csvpn.lingnan.edu.cn/",
        "https://other.lingnan.edu.cn/",
    ] {
        assert_eq!(
            store.get_request_values(&Url::parse(site).unwrap()).count(),
            0
        );
    }
}

#[tokio::test]
async fn expired_portal_is_a_login_error_for_both_html_and_json() {
    let form = r#"<form id="form"><input name="auth_type" value="local"></form>"#;
    for (path, status, body) in [
        ("/login?next=/", 200, ""),
        ("/", 200, ""),
        ("/http/abc/xsxk", 403, ""),
        ("/http/abc/xsxk", 302, ""),
        ("/http/abc/xsxk", 200, form),
    ] {
        assert!(matches!(
            response(path, status, body).doc().await,
            Err(Error::LoginFailed)
        ));
        assert!(matches!(
            response(path, status, body).jsonr::<String>().await,
            Err(Error::LoginFailed)
        ));
    }
    let value = response("/http/abc/xsxk", 200, r#"{"flag":"1"}"#)
        .jsonr::<crate::SelectCourseResponse>()
        .await
        .unwrap();
    assert!(value.is_success());
}
