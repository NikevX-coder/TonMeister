# Hoja de ruta

## Próximo

1. Validar en un teléfono real: sonido, consumo, llamadas, Bluetooth, Echo, equipos DLNA y DAC USB.
2. Probar la biblioteca y los controles de Spotify con una cuenta Premium y otra gratuita.
3. Continuidad de filtros entre pistas de un mismo álbum.
4. Salida bit-perfect USB en REFERENCE, donde el dispositivo la admita.
5. Decodificador ALAC propio, tras revisar licencia y tamaño.
6. ReplayGain y limitador de pico real.
7. Actualizar a `compileSdk` 37 y dependencias recientes. Requiere instalar la plataforma 37 y revisar el permiso de red local que Android asocia a esa versión, necesario para DLNA.

## Extensiones investigadas, no implementadas

Documentación oficial consultada el 2026-12-23.

### Discord Rich Presence

- **Viable en Android** desde Social SDK 1.10 y Android 7: publica la presencia sin vincular la cuenta si Discord está instalado y con sesión iniciada. [Guía de presencia](https://docs.discord.com/developers/discord-social-sdk/development-guides/setting-rich-presence), [móvil](https://docs.discord.com/developers/discord-social-sdk/core-concepts/mobile.md).
- **Requiere** registrar una aplicación en Discord e incluir su SDK.
- **Por resolver:** la documentación está orientada a juegos. Falta confirmar en los términos de Discord que se admite un reproductor de música.
- **Privacidad:** tendría que estar desactivada de fábrica, porque haría visible lo que se escucha.
