use std::io::{self, Write};

fn read(prompt: &str) -> io::Result<String> {
    print!("{prompt}");
    io::stdout().flush()?;
    let mut line = String::new();
    io::stdin().read_line(&mut line)?;
    Ok(line.trim().to_owned())
}

#[tokio::main]
async fn main() -> Result<(), Box<dyn std::error::Error>> {
    let mut client = lnu_elytra::Client::new();
    let ticket = std::env::var("LNU_CSVPN_TICKET")
        .map_err(|_| "请先在学校门户完成登录，仅将本次票据值放入 LNU_CSVPN_TICKET")?;
    client.login_csvpn(&ticket).await?;
    let query = read("已登录。输入课程号或完整教学班，回车退出：")?;
    if query.is_empty() {
        return Ok(());
    }
    client.init().await?;
    let course = client.fetch_courses(&query).await?;
    println!("课程号 {}", course.kch_id);
    for (index, row) in course.jxb.iter().enumerate() {
        println!("{}  {}  {}  {}", index + 1, row.jsxx, row.sksj, row.jxb_id);
    }
    if course.jxb.is_empty() {
        println!("没有匹配的教学班。");
        return Ok(());
    }
    let choice = read("选择序号，回车取消：")?;
    let Some(row) = choice
        .parse::<usize>()
        .ok()
        .and_then(|n| n.checked_sub(1))
        .and_then(|n| course.jxb.get(n))
    else {
        return Ok(());
    };
    println!("{}  {}  {}", course.kch_id, row.jsxx, row.sksj);
    if read("输入 YES 确认提交一次：")? == "YES" {
        let result = client.select_course(&course.kch_id, &row.do_id).await?;
        let status = if result.is_success() {
            "选课成功"
        } else {
            "选课失败"
        };
        println!("{status}  {}", result.msg().unwrap_or(""));
    }

    Ok(())
}
