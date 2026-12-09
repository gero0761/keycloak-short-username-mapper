# HBBK Keycloak-Erweiterungen

Plugins (Keycloak-„Provider“) für den Keycloak im Cluster `hbbk`. Keycloak selbst läuft mit dem offiziellen Image;
die Jar wird per Init-Container eingehängt (`platform/keycloak/keycloak.yaml` im Repo `hbbk-argocd`).

## Kurzname-Importer (`hbbk-short-username-idp-mapper`)

IdP-Mapper, der beim **ersten** Login über einen Identity Provider den Benutzernamen setzt:
`nachname` + Anfang des Vornamens, klein, `ä→ae ö→oe ü→ue ß→ss`, nur `a–z0–9`.

| Fall | Ergebnis |
|---|---|
| Max Mustermann | `mustermannm` |
| Marina Mustermann (Max existiert) | `mustermannmar` |
| Max Peter Mustermann (Max existiert) | `mustermannmaxp` |
| noch ein Max Mustermann | `mustermannmax` + Warnung im Log (Admin setzt Namen von Hand) |
| Jörg Müller-Lüdenscheidt | `muellerluedenscheidtj` |
| Konto mit gleicher E-Mail existiert | dessen Name (wird verknüpft) |

Vorhandene Konten werden nie umbenannt. Einrichtung: Identity provider → Mappers → Add mapper →
„Kurzname-Importer (nachname + Vorname)“, Sync mode `import`.

## Bauen und testen

```bash
podman run --rm --network=host -v "$PWD":/src:Z -v ~/.m2:/root/.m2:Z -w /src \
  docker.io/library/maven:3-eclipse-temurin-21 mvn -B package          # inkl. Unit-Tests
```

Integrationstest gegen ein Wegwerf-Keycloak (Version wie im Cluster):

```bash
podman run -d --name kc-plugin-test --network=host -e KC_BOOTSTRAP_ADMIN_USERNAME=admin -e KC_BOOTSTRAP_ADMIN_PASSWORD=admin \
  -v "$PWD/target/hbbk-keycloak-extensions.jar":/opt/keycloak/providers/hbbk-keycloak-extensions.jar:Z \
  quay.io/keycloak/keycloak:26.8.2 start-dev --http-port 18080 --http-management-port 19000
./test/it-broker-login.sh && podman rm -f kc-plugin-test
```

## Keycloak-Update

Version in `pom.xml` (`keycloak.version`) anheben, Unit- und Integrationstest laufen lassen. Die Mapper-Schnittstelle ist
in Keycloak als „internal SPI“ markiert (Warnung `KC-SERVICES0047` beim Start ist erwartet) und kann sich ändern;
dann schlägt der Build oder der Test fehl. Neues Image nur bauen, wenn sich am Plugin etwas ändert.
