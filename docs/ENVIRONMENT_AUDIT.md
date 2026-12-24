# Auditoría del entorno

- **Fecha:** 2026-12-23
- **Método:** ejecución directa de cada herramienta; una variable de entorno no se consideró prueba de instalación.
- **Carpeta de trabajo:** `D:\Proyectos\TonMeister`, vacía y sin repositorio Git antes de comenzar. No había nada que sobrescribir.

## Resultados

| Elemento | Resultado | Clasificación |
|---|---|---|
| Sistema operativo | Windows 11 Pro, 10.0.26300, 64 bits | INSTALADO Y VERIFICADO |
| Procesador | AMD Ryzen 5 7430U, 6 núcleos / 12 hilos, x86_64 | INSTALADO Y VERIFICADO |
| Memoria RAM | 21,8 GB totales; 3,8 GB libres al auditar | INSTALADO CON OBSERVACIONES |
| Disco | C: 78,9 GB libres; D: 175,4 GB libres | INSTALADO Y VERIFICADO |
| Android Studio | AI-261.23567.138 | INSTALADO Y VERIFICADO |
| Java en PATH / `JAVA_HOME` | Ausentes | REQUIERE CONFIGURACIÓN |
| JDK de Android Studio (JBR) | 21.0.10 | INSTALADO Y VERIFICADO |
| JDK gestionado por Gradle | Temurin 17.0.19 en `~/.gradle/jdks` | INSTALADO CON OBSERVACIONES (no se ejecutó) |
| Android SDK | `%LOCALAPPDATA%\Android\Sdk`, sin `ANDROID_HOME` | INSTALADO CON OBSERVACIONES |
| SDK Platforms | android-36, android-36.1 | INSTALADO Y VERIFICADO |
| SDK Platform 37 | Ausente | NO INSTALADO |
| Build Tools | 35.0.0, 36.0.0, 36.1.0 | INSTALADO Y VERIFICADO |
| Command-line Tools | `cmdline-tools/latest` | INSTALADO CON OBSERVACIONES (requiere Java en la sesión) |
| Gradle global | Ausente; no es necesario, se usa el wrapper | NO INSTALADO |
| Git | 2.56.0.windows.2 | INSTALADO Y VERIFICADO |
| Configuración de Git | Nombre y correo definidos; `core.autocrlf=true` | INSTALADO Y VERIFICADO |
| GitHub CLI | Ausente | NO INSTALADO |
| ADB | 37.0.1 | INSTALADO Y VERIFICADO |
| Dispositivos físicos | Ninguno conectado | NO VERIFICABLE |
| Emulador | 37.2.12.0, aceleración WHPX utilizable | INSTALADO Y VERIFICADO |
| Imágenes de sistema | android-36 y 36.1, Play Store, x86_64 | INSTALADO Y VERIFICADO |
| Claude Code | 2.1.199 | INSTALADO Y VERIFICADO |
| Repositorios Google, Maven Central, Gradle | HTTP 200 | INSTALADO Y VERIFICADO |

## Compatibilidad

- Android Gradle Plugin 9.5 exige Gradle 9.6.0, Build Tools 36.0.0 y JDK 17 como mínimos, y admite hasta la API 37 (documentación oficial).
- Las versiones más recientes de Compose UI, Navigation, Core, Lifecycle, Coil y OkHttp declaran `minCompileSdk=37`.
- **Decisión:** `compileSdk` 36, con la última versión estable de cada librería que lo admite. Evita instalar componentes sin autorización.

## Dependencias faltantes

- **Ninguna bloqueante** para compilar.
- Un teléfono con Android 15 o superior, para las pruebas en dispositivo real.

## Acciones recomendadas

1. Conectar un dispositivo físico con depuración USB para validar llamadas, Bluetooth y DAC USB.
2. Opcional, con autorización: instalar la plataforma 37 desde el SDK Manager y actualizar dependencias.
3. Cerrar aplicaciones pesadas al usar el emulador: la RAM libre es el recurso más limitado.

No se modificaron variables de entorno ni se instalaron herramientas globales. `JAVA_HOME` se define solo en la sesión que compila.

## Comandos utilizados

```powershell
Get-CimInstance Win32_OperatingSystem
Get-CimInstance Win32_Processor
Get-CimInstance Win32_LogicalDisk -Filter 'DriveType=3'
Get-Command java, gradle, git, gh, adb
Get-Content "$env:ProgramFiles\Android\Android Studio\product-info.json"
Get-Content "$env:ProgramFiles\Android\Android Studio\jbr\release"
Get-ChildItem "$env:LOCALAPPDATA\Android\Sdk\platforms"
& "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" devices -l
& "$env:LOCALAPPDATA\Android\Sdk\emulator\emulator.exe" -accel-check
git --version
claude --version
```
