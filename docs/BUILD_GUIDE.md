# Guía de compilación

## Requisitos

- JDK 17 o superior. Se usó el de Android Studio (21.0.10).
- SDK de Android: plataforma 36 y Build Tools 36.
- No hace falta instalar Gradle: el wrapper descarga la versión 9.6.0 y verifica su SHA-256.

## Preparar la sesión

No modifica el sistema; vale solo para la terminal abierta.

```powershell
$env:JAVA_HOME = "$env:ProgramFiles\Android\Android Studio\jbr"
```

```powershell
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
```

## Compilar

```powershell
.\gradlew.bat assembleDebug
```

```powershell
.\gradlew.bat assembleRelease
```

- Debug: `app/build/outputs/apk/debug/app-debug.apk`
- Release: `app/build/outputs/apk/release/app-release-unsigned.apk`. **Sin firmar no se puede instalar.**

## Configurar Spotify

Sin este paso todo lo demás funciona y la fuente Spotify aparece como no configurada.

1. En el [panel de desarrolladores de Spotify](https://developer.spotify.com/dashboard), crea una aplicación con **Web API** y **Android SDK**.
2. Registra exactamente esta dirección de retorno: `tonmeister://spotify-callback`
3. Añade el paquete `com.tonmeister.player` y la huella SHA-1 de **cada** clave con la que firmes. La de depuración se obtiene con:

```powershell
& "$env:JAVA_HOME\bin\keytool.exe" -list -v -keystore "$HOME\.android\debug.keystore" -alias androiddebugkey -storepass android
```

4. En «User Management», añade las cuentas que vayan a probarla.
5. Crea `secrets.properties` en la raíz del proyecto (Git lo ignora) con tu **Client ID** y compila:

```properties
tonmeister.spotify.clientId=TU_CLIENT_ID
```

También vale solo para una compilación:

```powershell
.\gradlew.bat assembleDebug "-Ptonmeister.spotify.clientId=TU_CLIENT_ID"
```

- **No uses el Client Secret:** la aplicación no lo necesita y se podría extraer del APK.
- **En el teléfono** hace falta la aplicación de Spotify con la sesión iniciada.
- **App Remote 0.8.0** no está en Maven. Gradle lo descarga de las [versiones oficiales](https://github.com/spotify/android-sdk/releases); no se copia al repositorio.

## Probar

Unitarias y lint:

```powershell
.\gradlew.bat test lint
```

Instrumentadas, con un **emulador**:

```powershell
.\gradlew.bat connectedDebugAndroidTest
```

- Crean y borran la carpeta `Music/TonmeisterTest`, y Gradle desinstala la app al terminar. No las ejecutes en un teléfono con datos de Tonmeister que quieras conservar.
- En el desarrollo se instalaron los APK y se lanzaron con `adb shell am instrument`; la tarea anterior de Gradle no se ejecutó.
- Los audios son sintéticos y se regeneran con `tools/generate_test_audio.py`.

## Firmar la versión Release

1. Crea tu clave y guárdala fuera del repositorio, con copia de seguridad. Si la pierdes, no podrás actualizar la app instalada.

```powershell
& "$env:JAVA_HOME\bin\keytool.exe" -genkeypair -v -keystore "$HOME\tonmeister.jks" -alias tonmeister -keyalg RSA -keysize 4096 -validity 10000
```

2. Crea `keystore.properties` en la raíz del proyecto. Git lo ignora.

```properties
storeFile=C:/Users/TU_USUARIO/tonmeister.jks
storePassword=...
keyAlias=tonmeister
keyPassword=...
```

3. Ejecuta `assembleRelease` de nuevo: el APK saldrá firmado.

## Publicar una versión

1. Sube `versionCode` y `versionName` en `app/build.gradle.kts`.
2. Compila y firma **siempre con la misma clave**. Con otra, Android no actualiza y hay que desinstalar.
3. Crea en [TonMeister-Releases](https://github.com/NikevX-coder/TonMeister-Releases/releases) una versión con etiqueta `vX.Y.Z` y adjunta el APK. La app compara esa etiqueta con la instalada.

La app consulta el repositorio de `tonmeister.repository`. Debe seguir siendo público y no contener código ni claves.

## Problemas conocidos

**«Unable to establish loopback connection».** Aparece si `TEMP` usa un nombre corto como `C3F3A~1.VEN`. Se evita en la sesión con:

```powershell
$env:JAVA_TOOL_OPTIONS = "-Djdk.net.unixdomain.tmpdir=$($env:USERPROFILE -replace '\\','/')/.gradle"
```

**Falta de memoria.** Detén Gradle antes de abrir el emulador con `.\gradlew.bat --stop`.
