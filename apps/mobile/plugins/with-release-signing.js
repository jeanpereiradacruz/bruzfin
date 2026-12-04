/**
 * Config plugin (KAN-38): assina o APK de release com a chave própria do BruzFin, nunca com a de debug.
 *
 * A pasta android/ é gerada pelo `expo prebuild` (não vai para o git), então a mudança no build.gradle é
 * feita aqui. A chave e as senhas vêm de variáveis de ambiente, lidas pelo Gradle na hora do build
 * (scripts/build-apk.sh): nada disso fica no repositório nem no bundle do app. Sem elas, o build de release
 * falha em vez de sair assinado com a chave de debug.
 */
const { withAppBuildGradle } = require('expo/config-plugins');

const MARKER = '// bruzfin: assinatura de release (plugins/with-release-signing.js)';

const RELEASE_SIGNING_CONFIG = `
        ${MARKER}
        release {
            def storeFilePath = System.getenv('BRUZFIN_RELEASE_STORE_FILE')
            if (storeFilePath) {
                storeFile file(storeFilePath)
                storePassword System.getenv('BRUZFIN_RELEASE_STORE_PASSWORD')
                keyAlias System.getenv('BRUZFIN_RELEASE_KEY_ALIAS')
                keyPassword System.getenv('BRUZFIN_RELEASE_KEY_PASSWORD')
            }
        }`;

/** Aplica a assinatura de release ao conteúdo do android/app/build.gradle. Idempotente. */
function applyReleaseSigning(gradle) {
  if (gradle.includes(MARKER)) return gradle;

  const signingConfigs = /(signingConfigs\s*\{\s*\n\s*debug\s*\{[^}]*\})/;
  if (!signingConfigs.test(gradle)) {
    throw new Error(
      'with-release-signing: bloco signingConfigs.debug não encontrado no build.gradle',
    );
  }
  let result = gradle.replace(signingConfigs, `$1${RELEASE_SIGNING_CONFIG}`);

  const releaseBuildType =
    /(buildTypes\s*\{[\s\S]*?\brelease\s*\{[\s\S]*?)signingConfig signingConfigs\.debug/;
  if (!releaseBuildType.test(result)) {
    throw new Error(
      'with-release-signing: buildTypes.release com a assinatura de debug não encontrado',
    );
  }
  result = result.replace(releaseBuildType, '$1signingConfig signingConfigs.release');
  return result;
}

const withReleaseSigning = (config) =>
  withAppBuildGradle(config, (gradleConfig) => {
    gradleConfig.modResults.contents = applyReleaseSigning(gradleConfig.modResults.contents);
    return gradleConfig;
  });

module.exports = withReleaseSigning;
module.exports.applyReleaseSigning = applyReleaseSigning;
