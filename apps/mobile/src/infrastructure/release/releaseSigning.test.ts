// Configuração de build do APK de produção (KAN-38): plugin de assinatura e versionCode.
const { applyReleaseSigning } = require('../../../plugins/with-release-signing') as {
  applyReleaseSigning: (gradle: string) => string;
};
const appConfig = require('../../../app.config') as (context: {
  config: Record<string, unknown>;
}) => { android: { versionCode: number; package: string }; plugins: unknown[] };

/** Trecho do android/app/build.gradle gerado pelo `expo prebuild` (SDK 58). */
const GENERATED_GRADLE = `
android {
    signingConfigs {
        debug {
            storeFile file('debug.keystore')
            storePassword 'android'
            keyAlias 'androiddebugkey'
            keyPassword 'android'
        }
    }
    buildTypes {
        debug {
            signingConfig signingConfigs.debug
        }
        release {
            // Caution! In production, you need to generate your own keystore file.
            // see https://reactnative.dev/docs/signed-apk-android.
            signingConfig signingConfigs.debug
            def enableShrinkResources = findProperty('android.enableShrinkResourcesInReleaseBuilds') ?: 'false'
            shrinkResources enableShrinkResources.toBoolean()
        }
    }
}
`;

const buildType = (gradle: string, name: string): string => {
  const buildTypes = gradle.slice(gradle.indexOf('buildTypes'));
  const start = buildTypes.indexOf(`${name} {`);
  return buildTypes.slice(start, buildTypes.indexOf('}', start));
};

describe('assinatura do APK de release', () => {
  const gradle = applyReleaseSigning(GENERATED_GRADLE);

  it('o build de release usa a chave própria, nunca a de debug', () => {
    expect(buildType(gradle, 'release')).toContain('signingConfig signingConfigs.release');
    expect(buildType(gradle, 'release')).not.toContain('signingConfigs.debug');
  });

  it('o build de debug continua com a chave de debug', () => {
    expect(buildType(gradle, 'debug')).toContain('signingConfig signingConfigs.debug');
  });

  it('a chave e as senhas vêm do ambiente do build, sem nada fixo no arquivo', () => {
    for (const variable of [
      'BRUZFIN_RELEASE_STORE_FILE',
      'BRUZFIN_RELEASE_STORE_PASSWORD',
      'BRUZFIN_RELEASE_KEY_ALIAS',
      'BRUZFIN_RELEASE_KEY_PASSWORD',
    ]) {
      expect(gradle).toContain(`System.getenv('${variable}')`);
    }
    expect(gradle.match(/storePassword '/g)).toHaveLength(1); // só a do debug.keystore
  });

  it('aplicar de novo não duplica nada', () => {
    expect(applyReleaseSigning(gradle)).toBe(gradle);
  });

  it('falha se o build.gradle gerado mudar de formato, em vez de seguir com a chave de debug', () => {
    expect(() => applyReleaseSigning('android { }')).toThrow(/signingConfigs\.debug/);
  });
});

describe('app.config.js', () => {
  const base = {
    name: 'BruzFin',
    android: { package: 'com.bruzfin.app' },
    plugins: ['expo-router'],
  };
  const original = process.env.BRUZFIN_VERSION_CODE;
  afterEach(() => {
    if (original === undefined) delete process.env.BRUZFIN_VERSION_CODE;
    else process.env.BRUZFIN_VERSION_CODE = original;
  });

  it('usa o versionCode do build e mantém o resto do app.json', () => {
    process.env.BRUZFIN_VERSION_CODE = '42';
    const config = appConfig({ config: base });
    expect(config.android).toEqual({ package: 'com.bruzfin.app', versionCode: 42 });
    expect(config.plugins).toEqual(['expo-router', './plugins/with-release-signing']);
  });

  it('em desenvolvimento, sem a variável, o versionCode é 1', () => {
    delete process.env.BRUZFIN_VERSION_CODE;
    expect(appConfig({ config: base }).android.versionCode).toBe(1);
  });

  it('recusa versionCode inválido', () => {
    process.env.BRUZFIN_VERSION_CODE = 'abc';
    expect(() => appConfig({ config: base })).toThrow(/BRUZFIN_VERSION_CODE/);
  });
});
