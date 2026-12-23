use crate::{
    Client, Error, def,
    error::R,
    utils::{ToHtml, UseInputValue},
};

impl Client {
    pub async fn check_login(&self) -> R<String> {
        self.session_user(def::LOGIN_URL).await
    }

    pub(super) async fn session_user(&self, path: &str) -> R<String> {
        self.get(path)?
            .send()
            .await?
            ._doc()
            .await?
            .use_val(&def::S_SESSION_USER_KEY)
            .ok()
            .filter(|s| !s.trim().is_empty())
            .map(str::to_owned)
            .ok_or(Error::LoginFailed)
    }
}
