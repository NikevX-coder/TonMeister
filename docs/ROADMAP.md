# Hoja de ruta

## Próximo

1. Validar en un teléfono real: sonido, consumo, llamadas, Bluetooth y DAC USB.
2. Continuidad de filtros entre pistas de un mismo álbum.
3. Salida bit-perfect USB en REFERENCE, donde el dispositivo la admita.
4. Decodificador ALAC propio, tras revisar licencia y tamaño.
5. ReplayGain y limitador de pico real.
6. Actualizar a `compileSdk` 37 y dependencias recientes. Requiere instalar la plataforma 37.

## Extensiones investigadas, no implementadas

Documentación oficial consultada el 2026-12-23.

### Discord Rich Presence

- **Viable en Android** desde Social SDK 1.10 y Android 7: publica la presencia sin vincular la cuenta si Discord está instalado y con sesión iniciada. [Guía de presencia](https://docs.discord.com/developers/discord-social-sdk/development-guides/setting-rich-presence), [móvil](https://docs.discord.com/developers/discord-social-sdk/core-concepts/mobile.md).
- **Requiere** registrar una aplicación en Discord e incluir su SDK.
- **Por resolver:** la documentación está orientada a juegos. Falta confirmar en los términos de Discord que se admite un reproductor de música.
- **Privacidad:** tendría que estar desactivada de fábrica, porque haría visible lo que se escucha.

### Spotify App Remote

- **Requiere la app de Spotify instalada,** que es la que reproduce. El SDK figura como beta. [Primeros pasos](https://developer.spotify.com/documentation/android/tutorials/getting-started).
- **Sin Audio Lab:** Spotify no permite aplicaciones que alteren su contenido.
- **Restricciones de la [política](https://developer.spotify.com/policy):** no mezclar ni solapar su audio, no integrarlo con contenido de otros servicios, streaming solo para cuentas Premium y sin uso comercial. La versión publicada indica vigencia desde el 7 de enero de 2027.
- **Conclusión:** encaja mal con Tonmeister. Solo tendría sentido como control remoto separado.
