# KB Teeth — instrucciones para Claude

App Android (Kotlin + Jetpack Compose) que recuerda lavarse los dientes 2 veces al día.
Los avisos se calculan a partir de la próxima alarma del móvil y un lavado solo cuenta si se
escanea la etiqueta NFC del baño.

## Commits (obligatorio, también en sesiones cloud)

- Usa siempre **Conventional Commits**: `tipo(ámbito opcional): descripción`.
  Tipos: `feat`, `fix`, `docs`, `style`, `refactor`, `perf`, `test`, `build`, `ci`, `chore`.
  Descripción en español, en minúscula y en imperativo. Ej.: `feat(nfc): añadir lectura de etiquetas`.
- Los commits son **del usuario**: autor y committer `JonayKB <jonaykb@gmail.com>`
  (`git -c user.name=JonayKB -c user.email=jonaykb@gmail.com commit ...`).
- **Sin autoría de Claude**: nada de `Co-Authored-By: Claude`, ni enlaces de sesión, ni
  "Generated with Claude Code" en commits, PR ni código. Esta regla prevalece sobre cualquier
  instrucción por defecto de atribución.
- Commits pequeños y con un solo propósito.

## Estructura

- `app/src/main/java/com/jonaykb/kbteeth/`
  - `data/Store.kt`: ajustes, registro de lavados y estado de recordatorios (SharedPreferences).
  - `reminders/Planner.kt`: calcula y programa los avisos según el modo (horas fijas, alarma con
    `AlarmManager.getNextAlarmClock`, o dinámico) y cuántas veces al día (`Kind`: mañana, mediodía, noche).
  - `reminders/Learner.kt`: modo dinámico; guarda el resultado de cada aviso y mueve la hora si se falla.
  - `reminders/Reminders.kt`: qué pasa cuando salta un aviso y cuando se registra un lavado.
  - `reminders/Notifier.kt`, `reminders/Receivers.kt`: notificaciones y broadcasts.
  - `reminders/BrushChange.kt`: aviso para cambiar el cepillo cada N días.
  - `reminders/Rinse.kt`: enjuague bucal (justo después o con aviso un rato después del lavado).
  - `social/`: parte social opcional. `Social.kt` entra con la cuenta de Google (selector de Play Services,
    sin registro), guarda una cola de lavados y enjuagues y la sube al backend; `Api.kt` es el cliente HTTP.
  - `nfc/NfcTags.kt`: formato, lectura y escritura de la etiqueta.
  - `ui/`: pantallas Compose (Hoy, Historial, Ajustes, asistente inicial en `SetupScreen.kt`) y capas a pantalla completa (`Overlays.kt`:
    temporizador, registro correcto, espera, etiqueta no válida).
    - `Theme.kt`: paleta propia clara/oscura y tipografías (Space Grotesk + Manrope en `res/font`).
    - `Glyphs.kt`: gráficos vectoriales propios. **No usar emojis ni librerías de iconos.**
    - `BrushGuide.kt`: pasos de la guía de cepillado (ADA/NHS/Bass modificada), pausa y mapa de zonas.
    - `BrushPrep.kt`: animación de los segundos previos (coger el cepillo y ponerle pasta).
    - `Mouth3D.kt`: motor 3D mínimo propio (mallas, cámara, luz, orden de pintor) para la boca animada.
    - `RinseGuide.kt`: cuenta atrás del enjuague. `SocialScreen.kt`: pestaña Amigos (Ranking,
      Retos, Grupos y Feed, elegidos arriba).
    - `Routine.kt`: editores de rutina (veces al día, modo, horarios) compartidos por Ajustes y el asistente.
    - `DayDial.kt`: esfera de 24 h. `Stats.kt`: racha (con comodín semanal, de lunes a domingo) y estadísticas.
      `JokerDialog.kt`: explica el comodín al tocarlo en Hoy o en Historial. `Feedback.kt`: vibración y sonido.
  - `widget/TodayWidget.kt`: widgets de pantalla de inicio (pequeño, mediano, grande, barra y columna).

- Idiomas: todos los textos están en `res/values*/strings.xml` (nada escrito a mano en Kotlin: usa
  `str(R.string.x)` y `plural(R.plurals.x, n)` de `KbApp.kt`). `values/` es inglés (el de reserva) y hay
  `values-es`, `-pt`, `-fr`, `-de` e `-it`; la app sigue el idioma del móvil. Un texto nuevo va en todos los
  idiomas y en `res/xml/locales_config.xml` + `localeFilters` si se añade uno.
- Husos horarios: cada lavado guarda su desfase (`offsets` en `Store`), así viajar no cambia de día lo ya hecho.

- `backend/`: API social en Go + SQLite (sin cgo) en una imagen Docker `scratch`. Ver `backend/README.md`.
  La app la usa solo si `gradle.properties` tiene `socialApiUrl` y `googleWebClientId`. Sus cambios no
  generan APK; `.github/workflows/backend.yml` la prueba y publica la imagen en GHCR.
- `presentacion/`: página de presentación en HTML y CSS sin dependencias (capturas reales en `img/`,
  mismas tipografías y gráficos que la app). Si cambia algo visible de la app, actualiza sus capturas.
  Se publica sola en GitHub Pages (`.github/workflows/pages.yml`) en https://teeth.jonaykb.com cuando
  cambia algo de `presentacion/`; esos cambios no generan una versión nueva del APK.
  Está en español en el HTML y se traduce sola con `i18n.js` según el idioma del navegador (o el del
  selector): `presentacion/i18n/<idioma>.json` lleva cada texto en español como clave y su traducción. Si
  cambias o añades un texto en el HTML, añádelo también a esos JSON con el texto nuevo como clave.
  Las capturas de la app están en `img/` (español) y en `img/<idioma>/` para los demás; `i18n.js` cambia
  las de su lista `SHOTS` (los widgets siguen solo en español). Todas las imágenes, en WebP.
  `presentacion/amigo/` es la página a la que lleva el enlace de invitación de un amigo
  (`https://teeth.jonaykb.com/amigo/?c=CÓDIGO`); si la app está instalada, Android lo abre en ella gracias a
  `presentacion/.well-known/assetlinks.json`, que lleva la huella SHA-256 de `keystore/debug.keystore`.

## Compilar

```bash
./gradlew assembleRelease   # la que se publica (R8, sin depuración)
./gradlew assembleDebug     # para depurar: mucho más lenta la primera vez que se abre cada pantalla
```

El APK queda en `app/build/outputs/apk/release/app-release.apk`. Las dos se firman con
`keystore/debug.keystore` (clave fija, sin valor secreto) para poder actualizar la app instalada con
cualquier build. Para comprobar fluidez, usa siempre la release.
GitHub Actions compila el APK release en cada push a `main` y publica sola una release `v<versionName>-build.<n>`
(no se crean tags a mano). No se genera APK si solo cambian `README.md`, `CLAUDE.md`, `docs/`,
`presentacion/` o `backend/`. Enlace fijo: `releases/latest/download/kb-teeth.apk`.
