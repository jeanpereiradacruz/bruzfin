/**
 * Configuração dinâmica do Expo por cima do app.json (KAN-38):
 * - versionCode: cada APK precisa de um número maior que o anterior para o Android aceitar a atualização.
 *   O scripts/build-apk.sh usa o número de commits da main; em desenvolvimento fica 1.
 * - assinatura de release com a chave própria (plugins/with-release-signing.js).
 */
module.exports = ({ config }) => {
  const versionCode = Number.parseInt(process.env.BRUZFIN_VERSION_CODE ?? '1', 10);
  if (!Number.isInteger(versionCode) || versionCode < 1) {
    throw new Error(`BRUZFIN_VERSION_CODE inválido: ${process.env.BRUZFIN_VERSION_CODE}`);
  }
  return {
    ...config,
    android: { ...config.android, versionCode },
    plugins: [...(config.plugins ?? []), './plugins/with-release-signing'],
  };
};
