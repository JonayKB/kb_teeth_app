# 🦷 KB Teeth

App Android para acordarte de lavarte los dientes **2 veces al día**, aunque cada día te levantes a una hora distinta.

<p>
  <img src="docs/screenshots/home_light.webp" width="200" />
  <img src="docs/screenshots/home_dark.webp" width="200" />
  <img src="docs/screenshots/history_light.webp" width="200" />
</p>
<p>
  <img src="docs/screenshots/timer_dark.webp" width="200" />
  <img src="docs/screenshots/success_light.webp" width="200" />
  <img src="docs/screenshots/settings_dark.webp" width="200" />
</p>
<p>
  <img src="docs/screenshots/friends_dark.webp" width="200" />
  <img src="docs/screenshots/friends_empty_light.webp" width="200" />
</p>

Presentación de la app: https://teeth.jonaykb.com (código en [`presentacion/`](presentacion/)).

## Cómo funciona

- **Configuración inicial**: al abrir la app por primera vez, un asistente pregunta cuántas veces al día,
  el modo de aviso, los horarios, cuánto insistir, el temporizador, el tema, los permisos y la etiqueta.
- **1, 2 o 3 lavados al día**: solo noche; mañana y noche; o mañana, después de comer y noche.
- **Tres modos de aviso**:
  - *Horas fijas*: siempre a la misma hora.
  - *Según tu alarma*: lee la próxima alarma del móvil. Mañana: 20 min después de que suene. Noche: calcula
    tu hora de dormir (alarma − 8 h) y avisa 30 min antes. Si no hay alarma, usa una hora de despertar por defecto.
  - *Dinámico*: empieza como el de la alarma. Cada aviso que se queda sin hacer caso se mueve hacia las
    horas en las que sí te has lavado los últimos días (si no hay datos, 15 min antes). Mientras aciertes, no se toca.
  - El aviso de después de comer va a una hora fija en todos los modos.
- **Insiste**: si no te lavas los dientes, repite el aviso cada 15 min (hasta 8 veces).
- **Solo cuenta en el baño**: tres formas de registrar el lavado, a elegir en el asistente o en Ajustes.
  - *Etiqueta NFC* (recomendada): acercas el móvil a una pegatina NFC pegada en el baño. La notificación
    no tiene botón de "hecho", así que no se puede hacer trampa desde la cama.
  - *Código QR*: la app genera un QR propio para imprimirlo y pegarlo junto al lavabo. Se escanea desde la app
    o desde el botón del aviso (escáner de Google Play Services, sin permiso de cámara).
  - *Solo botón*: "Ya me he lavado" en la pantalla de Hoy o en el aviso, sin comprobar nada.
- **Espera entre registros** (3 h por defecto): la etiqueta no cuenta dos veces seguidas.
  Mantener el móvil sobre la etiqueta solo cuenta como una lectura.
- **Guía de cepillado de 2 minutos** con animación 3D de la boca: 13 pasos (primero la cara de fuera de las
  4 zonas, luego la de masticar, después la de dentro y por último la lengua), con la cámara girando hacia la zona y el cepillo haciendo el movimiento
  recomendado. Antes, unos segundos con una animación de coger el cepillo y ponerle pasta. Se puede pausar
  si pasa algo y seguir después. El lavado cuenta al terminarla. Basada en las recomendaciones de la
  [ADA](https://www.mouthhealthy.org/all-topics-a-z/brushing-your-teeth/), el
  [NHS](https://www.nhs.uk/live-well/healthy-teeth-and-gums/how-to-keep-your-teeth-clean/) y la técnica de Bass modificada.
  Vibración propia al cambiar de zona (dos toques cortos) y otra más larga al cambiar de cara
  (fuera, masticar, dentro, lengua), para no tener que mirar el móvil.
- **Enjuague bucal** (desactivado por defecto): cuenta atrás de 30 s (ajustable) con consejos. Puede ir
  *justo después* del cepillado o *más tarde*, con un aviso a los 30 min (lo que recomiendan los dentistas,
  para no quitar el flúor de la pasta). Solo tras el lavado de la noche o tras todos.
- **Pantalla encendida** mientras dura el temporizador o el enjuague.
- **Amigos** (opcional): se entra con la cuenta de Google del móvil, sin registro. Arriba se elige entre
  *Ranking* (semana o mes, con ligas Bronce, Plata, Oro y Diamante), *Retos* de 7 días contra un amigo,
  *Grupos* con racha compartida y *Feed*. Desde la clasificación se puede avisar a un amigo que aún no se ha
  lavado. Cuenta más un lavado con etiqueta o QR que con el botón. Backend propio en [`backend/`](backend/README.md).
- **Respuesta al registrar**: animación, vibración y sonido (desactivable).
- **Hoy**: esfera de 24 h con tu sueño, tus lavados y los próximos avisos.
- **Historial**: racha, mejor racha, calendario de 5 semanas y tus horas habituales.
- **Comodín semanal** (desactivable): un día fallado por semana, de lunes a domingo, no rompe la racha. No suma,
  pero tampoco la corta, y solo tapa un día suelto entre días completos. Se marca en el calendario y, al tocarlo
  (ahí o en Hoy), explica cómo funciona.
- **Cambio de cepillo**: aviso cada 90 días (ajustable), como recomiendan los dentistas, con botones para
  marcarlo como cambiado o recordarlo mañana. También aparece en la pantalla Hoy.
- **Widgets** en cinco formatos con el mismo diseño que la app:
  - Pequeño (2×2): anillo con un tramo por lavado del día, estado del día y próximo aviso.
  - Mediano (4×1): además, la hora de cada lavado y la racha.
  - Grande (4×2): además, los últimos 7 días.
  - Barra horizontal (4×1): anillo, estado, próximo aviso y racha en una sola fila.
  - Columna vertical (1×4): anillo, hora de cada lavado del día, próximo aviso y racha.
- **Tema claro y oscuro** (o el del sistema).

Todo se puede ajustar en *Ajustes*.

## Instalación

1. Descarga el APK desde el móvil: <https://github.com/JonayKB/kb_teeth_app/releases/latest/download/kb-teeth.apk>
   (cada push a `main` publica una release nueva automáticamente).
2. Ábrelo en el móvil y permite instalar apps de origen desconocido.
3. Abre la app: te irá pidiendo los permisos que necesita. Luego, en **Ajustes**, escribe la etiqueta.
4. Pega la etiqueta junto al lavabo o el cepillo.

Etiquetas recomendadas: **NTAG213** o **NTAG215**.

## Desarrollo

```bash
./gradlew assembleRelease
```

La parte social necesita el backend (`backend/`, Docker) y un ID de cliente web de Google en
`gradle.properties` (`googleWebClientId`). Paso a paso en
[`docs/puesta-en-marcha-social.md`](docs/puesta-en-marcha-social.md).

## Créditos

Tipografías [Space Grotesk](https://github.com/floriankarsten/space-grotesk) y [Manrope](https://github.com/sharanda/manrope), con licencia SIL Open Font License 1.1.
