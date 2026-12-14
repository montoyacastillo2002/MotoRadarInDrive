# MotoRadar inDrive (Asistente Flotante para Moto)

Aplicación Android personalizada en **Kotlin** que se superpone encima de **inDrive** en tiempo real (sin tocar la pantalla ni aceptar viajes automáticamente). Todos los campos arrancan limpios para que los configures a tu gusto:

- **Precio por kilómetro en tiempo real** (`tarifa / (recogida + viaje)`).
- **Filtro de tarifa mínima por km** configurable.
- **Alerta en rojo con `✕` para montañas, lomas y subidas** con tu propia lista de zonas.
- **Modo "Voy hacia..." por cercanía geográfica real**: escribes una sola dirección o lugar (por ejemplo un estadio o barrio) y el radio en km, y la app detecta automáticamente viajes que terminen cerca de ese punto usando geocodificación nativa de Android.

## Cómo obtener el APK listo para instalar

1. **En la nube con GitHub (sin instalar nada):** sube esta carpeta a un repositorio nuevo en GitHub, ve a la pestaña **Actions** y descarga el archivo `MotoRadarInDrive-APK` (`app-debug.apk`).
2. **En Android Studio:** abre la carpeta y selecciona **Build > Build Bundle(s) / APK(s) > Build APK(s)**.
