import type { PageProps } from 'keycloakify/login/pages/PageProps';
import { EnvelopeIcon, SubmitButton } from '../components/fields';
import type { I18n } from '../i18n';
import type { KcContext } from '../KcContext';

type Props = PageProps<Extract<KcContext, { pageId: 'login-idp-link-email.ftl' }>, I18n>;

/**
 * Entrou com o Google e o email já tem conta BruzFin: para unir as duas, a pessoa prova que é dona da conta
 * pelo link enviado ao email, ou entra com a senha dela ("Tente outra forma" do Keycloak) (KAN-27).
 */
export default function LoginIdpLinkEmail({ kcContext, i18n, Template, doUseDefaultCss }: Props) {
  const { url, brokerContext, idpAlias, auth } = kcContext;
  const { msg, msgStr } = i18n;

  return (
    <Template
      kcContext={kcContext}
      i18n={i18n}
      doUseDefaultCss={doUseDefaultCss}
      headerNode={msg('bruzfinLinkIdpEmailTitle')}
      infoNode={
        <a className="bf-link" href={url.loginRestartFlowUrl}>
          {msg('bruzfinBackToLogin')}
        </a>
      }
    >
      <p className="bf-subtitle">{msg('bruzfinVerifySubtitle', brokerContext.username)}</p>
      <div className="bf-notice">
        <EnvelopeIcon />
        <span>{msg('bruzfinLinkIdpEmailBody', providerName(idpAlias))}</span>
      </div>
      <a className="bf-link bf-link--center" href={url.loginAction}>
        {msg('bruzfinResend')}
      </a>
      <a className="bf-link bf-link--center" href={url.loginAction}>
        {msg('bruzfinLinkIdpEmailContinue')}
      </a>
      {auth?.showTryAnotherWayLink ? (
        <form
          id="kc-select-try-another-way-form"
          className="bf-form"
          action={url.loginAction}
          method="post"
        >
          <input type="hidden" name="tryAnotherWay" value="on" />
          <SubmitButton label={msgStr('bruzfinLinkIdpUsePassword')} primary={false} />
        </form>
      ) : null}
    </Template>
  );
}

/** O realm só tem o Google; outro provedor aparece pelo alias. */
function providerName(alias: string) {
  return alias === 'google' ? 'Google' : alias;
}
