//! 岭南师范学院 WebVPN：门户使用浏览器认证，正方接口共用同一网关会话。
use crate::{Client, Error, def, error::R};
use reqwest::{Response, Url, redirect::Policy};
use scraper::{Html, Selector};
use std::sync::LazyLock;

#[cfg(test)]
mod tests;

pub(crate) fn is_gateway(url: &Url) -> bool {
    static GATEWAY: LazyLock<Url> = LazyLock::new(|| Url::parse(def::CSVPN_BASE).unwrap());
    url.origin() == GATEWAY.origin()
}

pub(crate) fn redirect_policy() -> Policy {
    Policy::custom(|attempt| {
        // 不让网关请求重定向至明文内网或其他站点，交互认证由浏览器完成。
        if attempt.previous().first().is_some_and(is_gateway) && !is_gateway(attempt.url()) {
            return attempt.stop();
        }
        Policy::default().redirect(attempt)
    })
}

pub(crate) fn check_response(response: &Response) -> R {
    let url = response.url();
    if is_gateway(url) {
        let status = response.status();
        if matches!(url.path().trim_end_matches('/'), "" | "/login" | "/logout")
            || status.is_redirection()
            || matches!(status.as_u16(), 401 | 403)
        {
            return Err(Error::LoginFailed);
        }
        response.error_for_status_ref()?;
    }
    Ok(())
}

pub(crate) fn is_login_page(doc: &Html) -> bool {
    static SIGN_IN: LazyLock<Selector> = LazyLock::new(|| {
        Selector::parse("#cas-login, form#form input[name='auth_type'], #second_login_form")
            .unwrap()
    });
    doc.select(&SIGN_IN).next().is_some()
}

impl Client {
    pub(crate) fn request_url(&self, path: &str) -> R<Url> {
        // 传入门户根地址或登录页时，先拼接教务路径，再转换一次。
        if is_gateway(&self.base_url)
            && matches!(self.base_url.path().trim_end_matches('/'), "" | "/login")
        {
            #[cfg(feature = "converter")]
            return crate::csvpn_converter(Url::parse(def::JW_BASE)?.join(path)?);
            #[cfg(not(feature = "converter"))]
            return Err(Error::Missing("请启用 csvpn 功能构建 WebVPN 客户端".into()));
        }
        let url = self.base_url.join(path)?;
        #[cfg(feature = "converter")]
        let url = (self.converter)(url)?;
        Ok(url)
    }

    /// 用本次浏览器认证的 WebVPN 票据登录正方。仅接受票据值，不接收整段 Cookie。
    /// 新会话只在登录成功后替换原客户端，不继承其他站点的 Cookie 和选课参数。
    #[cfg(feature = "csvpn")]
    pub async fn login_csvpn(&mut self, ticket: &str) -> R<String> {
        let mut vpn = Self::with_csvpn_ticket(ticket)?;
        let user = match vpn.jziotlogin().await {
            // 浏览器已经打开过正方时，也支持直接验证已有的教务会话。
            Err(Error::LoginFailed) => vpn.check_login().await?,
            other => other?,
        };
        *self = vpn;
        Ok(user)
    }

    #[cfg(feature = "csvpn")]
    fn with_csvpn_ticket(ticket: &str) -> R<Self> {
        let ticket = ticket.trim_matches(' ');
        if ticket.is_empty()
            || !ticket
                .bytes()
                .all(|b| b.is_ascii_graphic() && !matches!(b, b';' | b',' | b'"' | b'\\'))
            || ticket.starts_with(def::CSVPN_TICKET)
        {
            return Err(Error::InvalidVpnTicket);
        }

        let vpn = Self::new_with_base(Url::parse(def::CSVPN_BASE)?);
        vpn.insert_cookie(&format!(
            "{}={ticket}; Path=/; Secure; HttpOnly",
            def::CSVPN_TICKET
        ))
        .map_err(|_| Error::InvalidVpnTicket)?;
        Ok(vpn)
    }
}
