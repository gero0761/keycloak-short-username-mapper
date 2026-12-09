package io.github.gero0761.keycloak.shortusername;

import java.util.List;
import java.util.Map;
import org.jboss.logging.Logger;
import org.keycloak.broker.provider.AbstractIdentityProviderMapper;
import org.keycloak.broker.provider.BrokeredIdentityContext;
import org.keycloak.models.IdentityProviderMapperModel;
import org.keycloak.models.IdentityProviderSyncMode;
import org.keycloak.models.KeycloakSession;
import org.keycloak.models.RealmModel;
import org.keycloak.models.UserModel;
import org.keycloak.provider.ProviderConfigProperty;

/**
 * IdP-Mapper "Kurzname-Importer": setzt beim ersten Login über einen Identity Provider den Benutzernamen
 * nach dem Schema nachname + Anfang des Vornamens (Regeln siehe {@link ShortUsername}).
 * Wirkt nur beim Anlegen (Sync-Modus IMPORT); vorhandene Konten werden nie umbenannt.
 */
public class ShortUsernameIdpMapper extends AbstractIdentityProviderMapper {

    public static final String PROVIDER_ID = "short-username-idp-mapper";
    private static final Logger LOG = Logger.getLogger(ShortUsernameIdpMapper.class);

    @Override
    public String[] getCompatibleProviders() {
        return new String[] {ANY_PROVIDER};
    }

    @Override
    public String getDisplayCategory() {
        return "Preprocessor";
    }

    @Override
    public String getDisplayType() {
        return "Kurzname-Importer (nachname + Vorname)";
    }

    @Override
    public String getHelpText() {
        return "Setzt beim ersten Login den Benutzernamen auf nachname + Anfangsbuchstaben des Vornamens "
                + "(klein, Umlaute ersetzt). Bei Namensvettern so viele Buchstaben des Vornamens, bis er eindeutig ist, "
                + "dann weitere Vornamen, als Notlösung eine Zahl (mit Warnung im Log).";
    }

    @Override
    public List<ProviderConfigProperty> getConfigProperties() {
        return List.of();
    }

    @Override
    public String getId() {
        return PROVIDER_ID;
    }

    @Override
    public boolean supportsSyncMode(IdentityProviderSyncMode syncMode) {
        return syncMode == IdentityProviderSyncMode.IMPORT;
    }

    @Override
    public void preprocessFederatedIdentity(KeycloakSession session, RealmModel realm,
                                            IdentityProviderMapperModel mapperModel, BrokeredIdentityContext context) {
        String email = context.getEmail();
        if (email != null) {
            UserModel same = session.users().getUserByEmail(realm, email);
            if (same != null) {
                // gleiche Person: Namen des vorhandenen Kontos verwenden, Verknüpfung übernimmt der First-Broker-Ablauf
                context.setModelUsername(same.getUsername());
                return;
            }
        }

        String last = ShortUsername.normalize(context.getLastName());
        List<ShortUsername.Namesake> namesakes = last.isEmpty() ? List.of()
                : session.users().searchForUserStream(realm, Map.of(UserModel.SEARCH, context.getLastName()))
                    .filter(u -> ShortUsername.normalize(u.getLastName()).equals(last))
                    .map(u -> new ShortUsername.Namesake(u.getFirstName()))
                    .toList();

        ShortUsername.Result r = ShortUsername.generate(context.getFirstName(), context.getLastName(), namesakes,
                name -> session.users().getUserByUsername(realm, name) != null);

        if (r == null) {
            String fallback = email != null && email.contains("@")
                    ? ShortUsername.normalize(email.substring(0, email.indexOf('@'))) : null;
            LOG.warnf("Kurzname-Importer: Vor-/Nachname fehlen (IdP %s, Benutzer %s) - Benutzername %s",
                    context.getIdpConfig().getAlias(), context.getUsername(), fallback != null ? fallback : "unverändert");
            if (fallback != null && !fallback.isEmpty() && session.users().getUserByUsername(realm, fallback) == null) {
                context.setModelUsername(fallback);
            }
            return;
        }
        if (r.needsReview()) {
            LOG.warnf("Kurzname-Importer: Notlösung %s für %s %s - bitte von Hand einen eindeutigen Namen setzen",
                    r.username(), context.getFirstName(), context.getLastName());
        }
        context.setModelUsername(r.username());
    }
}
