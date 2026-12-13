# 🦷 KB Teeth

App Android para acordarte de lavarte los dientes **2 veces al día**, aunque cada día te levantes a una hora distinta.

## Cómo funciona

- **Avisos según tu alarma**: lee la próxima alarma del móvil.
  - ☀️ Mañana: te avisa 20 min después de que suene.
  - 🌙 Noche: calcula tu hora de dormir (alarma − 8 h) y te avisa 30 min antes.
  - Si no hay alarma, usa una hora de despertar por defecto.
- **Insiste**: si no te lavas los dientes, repite el aviso cada 15 min (hasta 8 veces).
- **Solo cuenta con NFC**: el lavado se registra acercando el móvil a una etiqueta NFC pegada en el baño.
  La notificación no tiene botón de "hecho", así que no se puede hacer trampa desde la cama.
- **Historial** de los últimos 30 días.

Todo se puede ajustar en *Ajustes*.

## Instalación

1. Descarga `kb-teeth.apk` de la última *Release* (o del artefacto de la última ejecución en *Actions*).
2. Ábrelo en el móvil y permite instalar apps de origen desconocido.
3. En **Ajustes** de la app: da los permisos, activa el NFC y escribe la etiqueta.
4. Pega la etiqueta junto al lavabo o el cepillo.

Etiquetas recomendadas: **NTAG213** o **NTAG215**.

## Desarrollo

```bash
./gradlew assembleDebug
```
