// Busca no Mailpit (http://localhost:8025, na máquina que roda o Maestro) o último email enviado para
// EMAIL e devolve em output.link o link com action token (confirmação de cadastro ou recuperação de senha).
const search = json(
  http.get(`http://localhost:8025/api/v1/search?query=${encodeURIComponent(`to:${EMAIL}`)}`).body,
);
if (!search.messages || search.messages.length === 0) {
  throw new Error(`Nenhum email para ${EMAIL} no Mailpit`);
}
const message = json(
  http.get(`http://localhost:8025/api/v1/message/${search.messages[0].ID}`).body,
);
const link = message.Text.match(/https?:\/\/\S+\/login-actions\/action-token\?\S+/);
if (!link) {
  throw new Error('Email sem link do Keycloak');
}
output.link = link[0];
