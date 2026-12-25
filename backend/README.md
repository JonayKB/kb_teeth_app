# KB Teeth · backend social

API mínima para la pestaña **Amigos** de la app: clasificación semanal y mensual, ligas, rachas de
grupo, retos de 7 días, avisos entre amigos y feed. La app funciona igual sin ella: solo sube los
lavados y enjuagues que ya guarda en el móvil.

- Go (solo la biblioteca estándar) + SQLite en Go puro (`modernc.org/sqlite`, sin cgo).
- Imagen `scratch` de unos 15 MB que usa unos 4 MB de RAM en reposo. Un solo fichero `.db`.
- No hay registro: se entra con la cuenta de Google del móvil (selector de cuentas de Play Services). El servidor
  comprueba el ID token con las claves públicas de Google y crea la cuenta la primera vez.

## Puesta en marcha

Guía completa paso a paso, con solución de problemas:
[`docs/puesta-en-marcha-social.md`](../docs/puesta-en-marcha-social.md).

### 1. Google Cloud (una vez)

En <https://console.cloud.google.com/> → *APIs y servicios*:

1. **Pantalla de consentimiento de OAuth**: tipo *Externo*, nombre "KB Teeth", publícala
   (solo pide `openid`, `email` y `profile`, que no necesitan revisión).
2. **Credenciales → Crear ID de cliente OAuth → Android**:
   - Paquete: `com.jonaykb.kbteeth`
   - SHA-1 (de `keystore/debug.keystore`, la clave fija con la que se firman todos los APK):
     `52:CB:39:B0:7A:6D:8C:D6:04:F7:43:98:F9:A1:83:BE:38:1F:03:DD`
3. **Credenciales → Crear ID de cliente OAuth → Aplicación web** (sin orígenes ni redirecciones).
   Copia su ID (`...apps.googleusercontent.com`). Es el que usan la app y el servidor; no es secreto.

Ponlo en `gradle.properties` de la raíz (`googleWebClientId=...`) y comprueba `socialApiUrl`.
Si falta alguno, la pestaña Amigos dice que no está disponible y el resto de la app sigue igual.

### 2. Servidor

```bash
cd backend
mkdir -p data && sudo chown 65534:65534 data   # el contenedor no corre como root
GOOGLE_CLIENT_ID=xxxx.apps.googleusercontent.com docker compose up -d --build
curl localhost:8080/healthz                     # ok
```

O sin compilar, con la imagen que publica GitHub Actions al cambiar `backend/`:

```bash
docker run -d --name kbteeth-api --restart unless-stopped -p 127.0.0.1:8080:8080 \
  -e GOOGLE_CLIENT_ID=xxxx.apps.googleusercontent.com -v "$PWD/data:/data" \
  ghcr.io/jonaykb/kbteeth-api:latest
```

Escucha en HTTP en `127.0.0.1:8080`: ponle delante un proxy con HTTPS. Con Caddy basta con:

```
teeth-api.jonaykb.com {
	reverse_proxy 127.0.0.1:8080
}
```

Copia de seguridad: el fichero `data/kbteeth.db` (con `sqlite3 data/kbteeth.db ".backup copia.db"`
se hace en caliente).

### Variables

| Variable           | Por defecto     | Qué es                                                        |
| ------------------ | --------------- | ------------------------------------------------------------- |
| `GOOGLE_CLIENT_ID` | (obligatoria)   | ID de cliente web; admite varios separados por comas          |
| `ADDR`             | `:8080`         | Dirección en la que escucha                                   |
| `DB_PATH`          | `/data/kbteeth.db` | Fichero SQLite                                             |
| `DEV_AUTH`         | (apagado)       | `1` acepta `dev:<id>:<nombre>` como token. **Solo en local.** |

## Pruebas

```bash
docker run --rm -v "$PWD":/src:z -w /src golang:1.24-alpine go test ./...
```

## Reglas

- **Puntos por lavado** (hasta el objetivo del día): 10, da igual si es con la etiqueta NFC, el QR o el botón;
  +2 si se terminó el temporizador, todo escalado por 2/objetivo, así que lavarse 1, 2 o 3 veces al
  día compite igual. **Día completo**: +5. **Enjuague**: +2 (uno al día).
- **Día**: como en la app, acaba a las 4:00 (hora del usuario): lavarse a las 0:30 cuenta para el día
  anterior. Cada evento lleva el desfase horario (`offset`, en segundos) del móvil al hacerlo y cuenta
  en su día de allí: al viajar a otro huso no se mueve ningún día ni se rompe la racha. Los eventos
  antiguos sin `offset` usan la zona del usuario.
- **Anti-trampas**: como mucho 3 lavados al día, al menos 30 min entre dos, nada de más de 400 días
  atrás (la app sube todo su historial al entrar) ni del futuro. Los ids de los eventos los pone la app (`b<hora>`, `r<hora>`), así que
  reenviar no duplica nada.
- **Racha**: días completos seguidos; hoy cuenta en cuanto se completa. Con el comodín activado en la
  app (`jokers`), un día sin completar por semana (de lunes a domingo) no la corta si el anterior
  está completo, igual que en la app.
- **Copia de seguridad**: todos los lavados y enjuagues quedan en la cuenta y `GET /v1/events` los
  devuelve para juntarlos con los de otro móvil; `PUT /v1/backup` guarda los ajustes (el mismo JSON
  que la app exporta a un fichero, hasta 200 KiB) y un móvil recién instalado los recupera al entrar.
- **Liga del mes**: según el porcentaje de días completos: Bronce, Plata (≥ 50 %), Oro (≥ 80 %) y
  Diamante (≥ 95 %).
- **Grupos** (hasta 20): la racha sube cada día que todos completan, contando a cada uno desde que entró.
- **Retos**: 7 días que empiezan el día después de aceptarlos. Gana quien complete más días y, si
  hay empate, quien tenga más puntos.
- **Avisos a un amigo**: uno al día por amigo, y solo si aún no ha completado el día. La app los
  recoge cada 15 min (sin Firebase).
- **Privacidad**: los amigos ven el nombre, los puntos, la racha y los lavados de hoy. La hora del
  último lavado solo se ve si se activa "Enseñar la hora". Al borrar la cuenta se borra todo del servidor.

## API

Todas en JSON, con `Authorization: Bearer <token>` salvo el login.

| Método y ruta                         | Qué hace                                          |
| ------------------------------------- | ------------------------------------------------- |
| `POST /v1/auth/google` `{idToken}`    | Entra (crea la cuenta la primera vez) → `{token, user}` |
| `GET/PUT/DELETE /v1/me`               | Perfil (`name`, `goal`, `tz`, `shareTimes`, `jokers`) / borrar cuenta |
| `POST /v1/logout`                     | Cierra esta sesión                                |
| `POST /v1/events` `{events:[…]}`      | Sube lavados y enjuagues → `{accepted:[ids]}`     |
| `GET /v1/events`                      | Todos tus lavados y enjuagues → `{events:[…]}`    |
| `GET/PUT /v1/backup`                  | Copia de ajustes → `{data, updatedAt}`            |
| `GET /v1/board?period=week\|month`    | Clasificación contigo y tus amigos                |
| `GET/POST /v1/friends`, `DELETE /v1/friends/{id}` | Amigos por código                     |
| `GET/POST /v1/groups`, `POST /v1/groups/join`, `DELETE /v1/groups/{id}` | Grupos          |
| `GET/POST /v1/challenges`, `POST /v1/challenges/{id}/accept\|decline` | Retos             |
| `POST /v1/nudges` `{friendId}`        | Avisar a un amigo                                 |
| `GET /v1/inbox`                       | Avisos sin ver y retos pendientes                 |
| `GET /v1/feed`                        | Lo último tuyo y de tus amigos (14 días)          |
