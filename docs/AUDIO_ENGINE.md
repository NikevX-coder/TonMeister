# Motor de audio

## Cadena

`Decodificador → DspAudioSink → DefaultAudioSink (Media3) → AudioTrack → AudioFlinger → salida`

Dentro del DSP: preamplificación → paso alto y bajo → graves → 10 bandas gráficas → 8 paramétricas → anchura estéreo → compresor → limitador.

**Por qué un `AudioSink` propio:** `DefaultAudioSink` omite los procesadores del usuario cuando la salida es de coma flotante, es decir, con FLAC y audio de 24 bits. `DspAudioSink` procesa antes de entregar el PCM. `FormatTest` lo comprueba formato por formato.

## Modos

- **NORMAL:** preamplificación, ecualizador gráfico y limitador.
- **ADVANCED:** la cadena completa.
- **REFERENCE:** Tonmeister no altera las muestras; solo las retrasa. **No garantiza salida bit-perfect**, porque Android puede mezclar y remuestrear.

## Precisión y formatos

- Cálculo interno en coma flotante de 64 bits.
- Entrada de 16 bits → salida de 16 bits, con dither TPDF cuando hay procesamiento.
- Entrada de 24 bits, 32 bits o float → salida float de 32 bits.
- PCM de 8 bits: se reproduce sin DSP.
- Coeficientes recalculados para cada frecuencia de muestreo. Respuesta probada de 44,1 a 192 kHz.

## Espectro

- **Toma:** `SpectrumTap` copia a mono la salida del DSP. Solo lee; `FormatTest` comprueba que REFERENCE entrega los mismos bytes con el espectro activo.
- **Sin latencia añadida:** el hilo de audio escribe en un anillo, sin bloqueos ni reservas. Sin nadie mirando, no copia nada.
- **Sincronía:** cada muestra conserva su instante y se analiza la que está sonando, no la última procesada, que va por delante lo que dure el búfer.
- **Análisis:** FFT de 2048 puntos con ventana de Hann, 32 bandas logarítmicas de 40 Hz a 16 kHz, subida de 30 ms y caída de 220 ms.
- **Consumo:** 40 análisis por segundo, solo con el modo a la vista; en pausa baja a 5 comprobaciones. El anillo ocupa 512 KB y se libera al salir. Por encima de 48 kHz se reduce antes de analizar.
- **Es una guía visual,** no un instrumento de medida: aplica 3 dB por octava para repartir las barras.
- **Bluetooth:** el retardo depende de lo que informe el dispositivo. Sin probar.

### Guía de ecualización

- **Qué compara:** el promedio de los últimos 10 segundos, ya ecualizados, con un balance típico aproximado de música grabada (`BalanceGuide`). El volumen no influye.
- **Cuándo avisa:** si una zona sobresale más de 6 dB, u 8 dB por debajo de 80 Hz y por encima de 8 kHz. Como máximo, tres zonas y tras 6 segundos de música.
- **Qué propone:** bajar el exceso menos 3 dB, con un tope de 6 dB, en la banda gráfica más próxima, y su equivalente paramétrico.
- **Límites:** no mide los altavoces ni los audífonos, no sabe si el exceso es intencionado y no propone realces. La curva es orientativa y no se ha calibrado con una colección de música.

## Estabilidad

- Biquads RBJ en forma directa I.
- Los coeficientes se interpolan durante 50 ms, en bloques de 32 muestras, para evitar chasquidos.
- Los valores se limitan a rangos seguros antes de llegar al motor; NaN e infinitos no se propagan.

## Latencia

- El limitador anticipa 2 ms. El retardo es constante y se compensa: cada pista sin pérdida conserva su número exacto de muestras.
- La latencia total depende además del búfer de `AudioTrack` y del dispositivo. No se ha medido.

## Recorte

- Límite de salida: −0,3 dBFS, medido sobre muestras. **No es un limitador de pico real** (*true peak*).
- Sin limitador, las muestras que superan 0 dBFS se cuentan y se muestran.
- «Compensar en preamp» resta el realce máximo de la curva.

## CPU

- Cadena completa a 192 kHz estéreo: 4,39 % de un núcleo del equipo de desarrollo (prueba JVM).
- Emulador: cerca de 1,5 % según el medidor de la app.
- **No medido en un teléfono.**

## Límites de Android

- **AudioFlinger** suele mezclar a una frecuencia fija. En el emulador es 48 kHz, así que el resto se remuestrea.
- **DAC USB:** la app muestra las frecuencias bit-perfect que declara el dispositivo, pero no activa esa salida. Sin probar.
- **Bluetooth:** el códec recomprime el audio y lo elige el sistema. El ecualizador se aplica antes. Sin probar.
- **DLNA:** el equipo recibe el archivo original y lo decodifica. No intervienen el DSP, el espectro ni los medidores.
- **Offload:** desactivado, porque impediría procesar el sonido.

## Limitaciones conocidas

- Con el DSP activo, los filtros se reinician entre pistas; un álbum continuo puede tener una discontinuidad breve. REFERENCE no se ve afectado.
