# 🦷 KB Teeth

App Android para acordarte de lavarte los dientes **2 veces al día**, aunque cada día te levantes a una hora distinta.

<p>
  <img src="docs/screenshots/home_light.png" width="200" />
  <img src="docs/screenshots/home_dark.png" width="200" />
  <img src="docs/screenshots/history_light.png" width="200" />
</p>
<p>
  <img src="docs/screenshots/timer_dark.png" width="200" />
  <img src="docs/screenshots/success_light.png" width="200" />
  <img src="docs/screenshots/settings_dark.png" width="200" />
</p>

## Cómo funciona

- **Avisos según tu alarma**: lee la próxima alarma del móvil.
  - Mañana: te avisa 20 min después de que suene.
  - Noche: calcula tu hora de dormir (alarma − 8 h) y te avisa 30 min antes.
  - Si no hay alarma, usa una hora de despertar por defecto.
- **Insiste**: si no te lavas los dientes, repite el aviso cada 15 min (hasta 8 veces).
- **Solo cuenta con NFC**: el lavado se registra acercando el móvil a una etiqueta NFC pegada en el baño.
  La notificación no tiene botón de "hecho", así que no se puede hacer trampa desde la cama.
- **Espera entre registros** (3 h por defecto): la etiqueta no cuenta dos veces seguidas.
- **Temporizador de 2 minutos** con las 4 zonas de la boca; el lavado cuenta al terminarlo.
- **Respuesta al registrar**: animación, vibración y sonido (desactivable).
- **Hoy**: esfera de 24 h con tu sueño, tus lavados y los próximos avisos.
- **Historial**: racha, mejor racha, calendario de 5 semanas y tus horas habituales.
- **Widget** con los lavados de hoy y el próximo aviso.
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
./gradlew assembleDebug
```

## Créditos

Tipografías [Space Grotesk](https://github.com/floriankarsten/space-grotesk) y [Manrope](https://github.com/sharanda/manrope), con licencia SIL Open Font License 1.1.
