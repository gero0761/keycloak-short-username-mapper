# Keycloak Short Username Mapper

Keycloak-Plugin („Provider“), das beim ersten Login über einen Identity Provider kurze Benutzernamen erzeugt.
Keycloak selbst bleibt das offizielle Image: Die Jar kommt per Init-Container aus dem Image
`ghcr.io/gero0761/keycloak-short-username-mapper:<version>` in `/opt/keycloak/providers`
(Beispiel: `platform/keycloak/keycloak.yaml` im Repo `hbbk-argocd`).

## Kurzname-Importer (`short-username-idp-mapper`)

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
  -v "$PWD/target/keycloak-short-username-mapper.jar":/opt/keycloak/providers/keycloak-short-username-mapper.jar:Z \
  quay.io/keycloak/keycloak:26.8.2 start-dev --http-port 18080 --http-management-port 19000
./test/it-broker-login.sh && podman rm -f kc-plugin-test
```

## Keycloak-Update

Version in `pom.xml` (`keycloak.version`) anheben, Unit- und Integrationstest laufen lassen. Die Mapper-Schnittstelle ist
in Keycloak als „internal SPI“ markiert (Warnung `KC-SERVICES0047` beim Start ist erwartet) und kann sich ändern;
dann schlägt der Build oder der Test fehl. Neues Image nur bauen, wenn sich am Plugin etwas ändert.

## Veröffentlichen

GitHub Actions (`.github/workflows/image.yaml`) baut bei jedem Push, führt Unit- und Integrationstest aus und schiebt das
Image nach GHCR. Release: `VERSION` anheben, committen, `git tag v<version> && git push --tags` → Image `:<version>`.

## Einbinden (Keycloak-Operator)

```yaml
spec:
  unsupported:
    podTemplate:
      spec:
        initContainers:
          - name: keycloak-plugins
            image: ghcr.io/gero0761/keycloak-short-username-mapper:0.1.0
            volumeMounts: [{name: providers, mountPath: /providers}]
        containers:
          - volumeMounts: [{name: providers, mountPath: /opt/keycloak/providers, readOnly: true}]
        volumes:
          - {name: providers, emptyDir: {}}
```
