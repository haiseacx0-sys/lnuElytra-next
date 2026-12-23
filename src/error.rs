use thiserror::Error;

#[derive(Error, Debug)]
pub enum Error {
    #[error("Login failed")]
    LoginFailed,

    #[error("WebVPN 返回的内容不是有效的教务数据")]
    InvalidVpnResponse,

    #[cfg(feature = "csvpn")]
    #[error("无效的 WebVPN 票据，请在学校网页重新登录")]
    InvalidVpnTicket,

    #[error("[init_firstXkkzId] 不存在，未到选课时间")]
    NotyetStarted,

    #[error("[{0}] 找不到教学班")]
    JxbNotFound(&'static str),

    #[error("Missing field: {0}")]
    Missing(String),

    #[error("RSA error: {0}")]
    Rsa(#[from] rsa::errors::Error),

    #[error("Reqwest error: {0}")]
    Reqwest(#[from] reqwest::Error),

    #[error("UrlParseError: {0}")]
    UrlParseError(#[from] url::ParseError),

    #[error("Base64 decode error: {0}")]
    Base64Decode(#[from] base64::DecodeError),

    #[error("Cookie error: {0}")]
    CookieError(#[from] cookie_store::CookieError),

    #[cfg(feature = "converter")]
    #[error("Converter error: {0}")]
    ConverterError(#[from] webvpn_converter::Error),
}

pub type R<T = ()> = Result<T, Error>;
