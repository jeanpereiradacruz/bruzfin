import type { PageProps } from 'keycloakify/login/pages/PageProps';
import type { I18n } from '../i18n';
import type { KcContext } from '../KcContext';

type Props = PageProps<Extract<KcContext, { pageId: 'select-authenticator.ftl' }>, I18n>;

/** "Tente outra forma": escolher como provar que a conta é sua (link por email ou senha) (KAN-27). */
export default function SelectAuthenticator({ kcContext, i18n, Template, doUseDefaultCss }: Props) {
  const { url, auth } = kcContext;
  const { msg, advancedMsgStr } = i18n;

  return (
    <Template
      kcContext={kcContext}
      i18n={i18n}
      doUseDefaultCss={doUseDefaultCss}
      headerNode={msg('loginChooseAuthenticator')}
    >
      <form
        id="kc-select-credential-form"
        className="bf-form"
        action={url.loginAction}
        method="post"
      >
        {auth.authenticationSelections.map((selection) => (
          <button
            key={selection.authExecId}
            type="submit"
            name="authenticationExecution"
            value={selection.authExecId}
            className="bf-option"
          >
            <span className="bf-option__title">{advancedMsgStr(selection.displayName)}</span>
            <span className="bf-option__hint">{advancedMsgStr(selection.helpText)}</span>
          </button>
        ))}
      </form>
    </Template>
  );
}
