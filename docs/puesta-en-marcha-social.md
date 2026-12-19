# Puesta en marcha de la parte social

Pasos para que funcione la pestaña **Amigos** (ranking, retos, grupos, feed y avisos entre amigos).
El resto de la app no necesita nada de esto: mientras falte algo, Amigos dice "Aún no disponible"
y todo lo demás funciona igual.

Hacen falta tres cosas:

1. Dos **IDs de cliente OAuth** de Google (uno Android y uno web).
2. El **servidor** (`backend/`) en marcha con HTTPS en `https://teeth-api.jonaykb.com`.
3. El ID web en **`gradle.properties`**, y una versión nueva del APK.

---

## 1. Google Cloud: los IDs de cliente

No hay registro en la app: se entra con la cuenta de Google del móvil. Para eso, Google tiene que
conocer la app (ID **Android**) y emitir tokens dirigidos a tu servidor (ID **web**).

### 1.1. Crear el proyecto

1. Entra en <https://console.cloud.google.com/>.
2. Arriba, en el selector de proyectos, pulsa **Proyecto nuevo**. Nombre: `KB Teeth`. Créalo y selecciónalo.

### 1.2. Google Auth Platform: marca y público

Busca **Google Auth Platform** en la barra de arriba. El menú de la izquierda tiene: Descripción
general, Información de la marca, Público, Clientes, Acceso a los datos...

1. **Información de la marca** (si en vez del formulario sale **Comenzar**, púlsalo; es el mismo asistente):
   - Nombre de la app: `KB Teeth`
   - Correo de asistencia: el tuyo
   - Público / tipo de usuarios: **Externo**
   - Información de contacto: el tuyo
   - Guarda. No hace falta tocar **Acceso a los datos**: solo se usan `openid`, `email` y
     `profile`, que no necesitan verificación de Google.
2. **Público** → **Publicar app** → confirmar. El estado pasa de *Prueba* a **En producción**.
   Si la dejas en *Prueba*, solo podrán entrar las cuentas que añadas ahí como usuarios de prueba (máximo 100).

### 1.3. ID de cliente Android

1. **Clientes** → **Crear cliente** (o el botón **Crear cliente de OAuth** de Descripción general).
2. Tipo de aplicación: **Android**.
3. Rellena:
   - Nombre: `KB Teeth Android`
   - Nombre del paquete: `com.jonaykb.kbteeth`
   - Huella SHA-1: `52:CB:39:B0:7A:6D:8C:D6:04:F7:43:98:F9:A1:83:BE:38:1F:03:DD`
4. Crear. **Este ID no se copia en ningún sitio**: solo autoriza a la app firmada con esa clave.

La SHA-1 es la de `keystore/debug.keystore`, la clave fija con la que se firman todos los APK
(los locales y los de GitHub Actions). Para comprobarla:

```bash
keytool -list -v -keystore keystore/debug.keystore -storepass android -alias androiddebugkey | grep SHA1
```

Si algún día cambias la clave de firma, crea otro ID Android con la SHA-1 nueva.

### 1.4. ID de cliente web

1. **Clientes** → **Crear cliente** otra vez.
2. Tipo de aplicación: **Aplicación web**.
3. Nombre: `KB Teeth servidor`. **No** añadas orígenes ni URIs de redirección.
4. Crear y **copia el ID** (luego lo ves en **Clientes**), que tiene esta forma: `1234567890-abc...xyz.apps.googleusercontent.com`.
   Ignora el "secreto del cliente": no se usa.

Este ID va en dos sitios: en la app (`googleWebClientId`) y en el servidor (`GOOGLE_CLIENT_ID`).
No es secreto: acaba dentro del APK.

> **Por qué hacen falta dos IDs:** la app pide el token a Google indicando el ID **web**, y Google
> lo firma "para" ese ID. El servidor comprueba que el token lleva exactamente ese ID, así no acepta
> tokens emitidos para otras apps. El ID Android solo sirve para que Google reconozca que quien lo
> pide es tu app (por el paquete y la firma).

---

## 2. El servidor

API en Go + SQLite dentro de una imagen Docker de unos 15 MB. Hace falta una máquina con Docker
y un dominio apuntando a ella. Detalles y API completa en [`backend/README.md`](../backend/README.md).

### 2.1. DNS

En el proveedor del dominio `jonaykb.com`, crea un registro:

| Tipo | Nombre | Valor               |
| ---- | ------ | ------------------- |
| A    | `teeth-api` | IP pública del servidor |

(Y otro `AAAA` si tiene IPv6). En Cloudflare puede ir con el proxy activado (nube naranja), con
el modo SSL en **Full (strict)**. El nombre tiene que ser de **un solo nivel** (`teeth-api`, no
`api.teeth`): el certificado gratuito de Cloudflare solo cubre `*.jonaykb.com`, y con dos niveles la
conexión HTTPS falla.

### 2.2. Arrancar la API

Con la imagen que publica GitHub Actions (workflow **Backend**, al cambiar algo de `backend/`):

```bash
mkdir -p ~/kbteeth/data && cd ~/kbteeth
sudo chown 65534:65534 data            # el contenedor no corre como root

docker run -d --name kbteeth-api --restart unless-stopped \
  -p 127.0.0.1:8080:8080 \
  -e GOOGLE_CLIENT_ID=TU_ID_WEB.apps.googleusercontent.com \
  -v "$PWD/data:/data" \
  ghcr.io/jonaykb/kbteeth-api:latest

curl localhost:8080/healthz             # → ok
```

Si el paquete de GHCR es privado, entra antes con `docker login ghcr.io`, o hazlo público en
GitHub → tu perfil → **Packages** → `kbteeth-api` → **Package settings** → **Change visibility**.

O compilándola en el propio servidor:

```bash
git clone https://github.com/JonayKB/kb_teeth_app && cd kb_teeth_app/backend
mkdir -p data && sudo chown 65534:65534 data
GOOGLE_CLIENT_ID=TU_ID_WEB.apps.googleusercontent.com docker compose up -d --build
```

### 2.3. HTTPS

Android no deja usar HTTP sin cifrar, así que hace falta un proxy con certificado. Con **Caddy**
(saca y renueva el certificado solo), en `/etc/caddy/Caddyfile`:

```
teeth-api.jonaykb.com {
	reverse_proxy 127.0.0.1:8080
}
```

```bash
sudo systemctl reload caddy
curl https://teeth-api.jonaykb.com/healthz   # → ok
```

Con nginx o Traefik es lo mismo: HTTPS en `teeth-api.jonaykb.com` → `127.0.0.1:8080`.

### 2.4. Actualizar y copias de seguridad

```bash
docker pull ghcr.io/jonaykb/kbteeth-api:latest
docker rm -f kbteeth-api && docker run ...   # el mismo comando de 2.2

# Copia en caliente de la base de datos (todo está en un fichero):
sqlite3 ~/kbteeth/data/kbteeth.db ".backup ~/kbteeth/copia-$(date +%F).db"
```

---

## 3. La app

1. En `gradle.properties`, en la raíz del repo:

   ```properties
   socialApiUrl=https://teeth-api.jonaykb.com
   googleWebClientId=TU_ID_WEB.apps.googleusercontent.com
   ```

2. Commit y push a `main`. GitHub Actions publica el APK y la app se actualiza sola desde
   Ajustes → Versión nueva (o con el enlace fijo de las releases).
3. En el móvil: **Amigos** → **Entrar con Google** → elige la cuenta.

---

## 4. Comprobar que todo funciona

- [ ] `curl https://teeth-api.jonaykb.com/healthz` responde `ok`.
- [ ] En Amigos aparece **Entrar con Google** (y no "Aún no disponible").
- [ ] Al entrar sale tu nombre arriba y tu código en **Ranking** → **Añadir amigos**.
- [ ] Tus lavados de las últimas 2 semanas aparecen en tus puntos.
- [ ] Desde otro móvil (otra cuenta), añadir por código o QR y ver al otro en el ranking.
- [ ] Recordarle a un amigo que se lave: le llega la notificación en unos 15 minutos como mucho.

## 5. Si algo falla

| Síntoma | Causa probable |
| ------- | -------------- |
| "Aún no disponible" | Falta `socialApiUrl` o `googleWebClientId` en `gradle.properties`, o el APK es anterior. |
| Al pulsar **Entrar con Google** no sale nada o sale un error de desarrollador | El ID Android no coincide: revisa el paquete `com.jonaykb.kbteeth` y la SHA-1. Los cambios en Google Cloud pueden tardar unos minutos. |
| "No hay ninguna cuenta de Google en este móvil" | Añade una cuenta en Ajustes del sistema → Cuentas. |
| "No se pudo comprobar la cuenta de Google" | El `GOOGLE_CLIENT_ID` del servidor no es el mismo ID **web** que lleva la app, o se puso el ID Android por error. |
| "Sin conexión con el servidor" | DNS, HTTPS o el contenedor caído: prueba el `curl` de `/healthz` desde fuera. |
| Solo pueden entrar algunas cuentas | La app sigue en modo *Prueba*: **Público** → **Publicar app** (paso 1.2). |
| El contenedor se reinicia con errores de permisos | La carpeta `data` no es del usuario 65534: `sudo chown 65534:65534 data`. |

Logs del servidor: `docker logs -f kbteeth-api`.

## 6. Probar en local sin Google

El servidor acepta tokens falsos `dev:<id>:<nombre>` si se arranca con `DEV_AUTH=1`.
**Nunca en producción.**

```bash
cd backend && docker build -t kbteeth-api .
docker run --rm -e DEV_AUTH=1 -p 127.0.0.1:18080:8080 kbteeth-api
curl -X POST localhost:18080/v1/auth/google -d '{"idToken":"dev:ana:Ana"}'   # → {"token": ...}
```

Para ver la app contra este servidor: `adb reverse tcp:18080 tcp:18080`, y compila con
`-PsocialApiUrl=http://127.0.0.1:18080 -PgoogleWebClientId=prueba`, añadiendo temporalmente
`android:usesCleartextTraffic="true"` al `<application>` del manifiesto (no lo subas). Como no hay
Google, para entrar hay que escribir el token en las preferencias de la app (`socialToken` en
`shared_prefs/kbteeth.xml`, con `adb shell run-as com.jonaykb.kbteeth`).
