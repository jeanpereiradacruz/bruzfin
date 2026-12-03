// Cria no Keycloak local (http://localhost:8180, na máquina que roda o Maestro) um usuário novo com email
// confirmado e senha Teste1234, para fluxos que mudam a senha sem mexer no usuário de teste do realm.
// Usa o admin do .env local: KEYCLOAK_ADMIN_USER / KEYCLOAK_ADMIN_PASSWORD (padrão do .env.example).
const adminUser = typeof KEYCLOAK_ADMIN_USER === 'undefined' ? 'admin' : KEYCLOAK_ADMIN_USER;
const adminPassword =
  typeof KEYCLOAK_ADMIN_PASSWORD === 'undefined' ? 'admin-local' : KEYCLOAK_ADMIN_PASSWORD;

const token = json(
  http.post('http://localhost:8180/realms/master/protocol/openid-connect/token', {
    headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: `grant_type=password&client_id=admin-cli&username=${encodeURIComponent(adminUser)}&password=${encodeURIComponent(adminPassword)}`,
  }).body,
).access_token;
if (!token) {
  throw new Error('Não foi possível entrar como admin no Keycloak local');
}

const email = `e2e-${Date.now()}@bruzfin.local`;
const created = http.post('http://localhost:8180/admin/realms/bruzfin/users', {
  headers: { 'Content-Type': 'application/json', Authorization: `Bearer ${token}` },
  body: JSON.stringify({
    username: email,
    email,
    firstName: 'Pessoa',
    lastName: 'Recuperação',
    enabled: true,
    emailVerified: true,
    credentials: [{ type: 'password', value: 'Teste1234', temporary: false }],
  }),
});
if (created.status !== 201) {
  throw new Error(`Usuário não criado: HTTP ${created.status}`);
}
output.email = email;
