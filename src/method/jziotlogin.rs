use crate::{Client, def, error::R};

impl Client {
    pub async fn jziotlogin(&mut self) -> R<String> {
        self.session_user(def::JZIOTLOGIN_URL).await
    }
}
