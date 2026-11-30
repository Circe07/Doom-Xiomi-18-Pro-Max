# Rear Doom 🔥 — Doom en la pantalla trasera del Xiaomi 18 Pro / Pro Max

App Android que ejecuta **Doom de verdad** (motor original vía [doomgeneric](https://github.com/ozkl/doomgeneric))
y lo pinta en la **pantallita trasera**. La pantalla principal se queda como **mando táctil**.

Viene con **Freedoom Phase 1** (libre, compatible con Doom 1). Si tienes el `DOOM.WAD`/`DOOM1.WAD`/`DOOM2.WAD`
original, lo puedes usar (ver abajo).

---

## 1. Conseguir el APK

### Opción A — GitHub Actions (sin instalar nada en el PC)
1. Crea un repositorio nuevo en GitHub (puede ser privado).
2. Sube **todo** el contenido de esta carpeta (incluida `.github/`). Desde la web: *Add file → Upload files*
   y arrastra todo. (El WAD pesa 28 MB; si te da problemas, no lo subas: el workflow lo descarga solo).
3. Ve a la pestaña **Actions** → se ejecuta "Compilar APK" (~5 min).
4. Abre la ejecución terminada → abajo, en **Artifacts**, descarga `RearDoom-apk` (es un .zip con el `.apk`).

### Opción B — Android Studio
1. *File → Open* → esta carpeta. Deja que sincronice (te pedirá instalar NDK 27 y CMake 3.22: acepta).
2. *Build → Build APK(s)*. Sale en `app/build/outputs/apk/`.

## 2. Instalar en el Xiaomi
- Pasa el `.apk` al móvil y ábrelo (acepta "instalar apps desconocidas").
- O por cable: `adb install -r app-release.apk`

## 3. Jugar
Abre **Rear Doom** con el móvil en horizontal.

- Si todo va bien, abajo pone **"▶ Doom está en la PANTALLA TRASERA"** y la imagen sale atrás.
- Si la trasera no deja, la app juega en la principal y te avisa. Así al menos ves que el juego funciona.

**Controles en la pantalla principal**
| Control | Qué hace |
|---|---|
| Círculo izquierdo | Andar / girar (admite diagonales) |
| DISPARAR | Disparar |
| ABRIR | Abrir puertas / activar interruptores |
| CORRER | Interruptor de correr |
| STRAFE | Mantener + izquierda/derecha = moverse de lado |
| ARMA | Cambia de arma (1→7) |
| MENÚ / OK / MAPA / SÍ | Esc / Enter / Tab / "y" (para confirmar salir) |

**Botones de abajo**
- *Pantalla: trasera/principal*: dónde se ve el juego.
- *Imagen: 4:3/estirada*: proporción original o pantalla completa.
- *Mando atrás: sí/no*: pone un mando pequeño **en la propia pantalla trasera** (para jugar mirando solo la trasera).
- *Info*: lista las pantallas que ve Android. **Si algo falla, hazle captura a esto y pásamela.**

También funciona con **mando Bluetooth** (A disparar, B abrir, X correr, Y arma, L1/R1 strafe, Start menú)
y con teclado (flechas, WASD, Ctrl, Espacio, Shift).

## 4. Usar el WAD original
Copia `doom.wad`, `doom1.wad` o `doom2.wad` a:
```
Android/data/com.alejandro.reardoom/files/
```
(la carpeta aparece tras abrir la app una vez). Al reiniciar la app lo usará en lugar de Freedoom.

## 5. Si no sale en la trasera
La app prueba dos cosas, en este orden:
1. **Presentation**: la API oficial de Android para pantallas secundarias.
2. **Activity en otro display** (`setLaunchDisplayId`).

Si Xiaomi no expone la pantalla trasera como un display normal, ninguna de las dos funcionará.
Pruebas útiles por ADB (con depuración USB activada):
```
adb shell dumpsys display | grep -iE "mDisplayId|uniqueId|DisplayDeviceInfo"
adb shell cmd display get-displays
adb logcat -s RearDoom
```
Si en esa lista aparece un display con id (por ejemplo `2`), prueba también:
```
adb shell am start --display 2 -n com.alejandro.reardoom/.RearGameActivity
```
(con *Mando atrás: sí* activado previamente, para tener controles allí).

## Notas
- Sin sonido en esta versión (doomgeneric no trae audio; se puede añadir con OpenSL/AAudio).
- La app mantiene la pantalla principal encendida mientras juegas; bájale el brillo si molesta.
- Salir: MENÚ → Quit Game → SÍ.

## Licencias
- Motor: doomgeneric / Chocolate Doom / Doom de id Software — **GPL v2** (`app/src/main/cpp/doomgeneric/LICENSE.txt`).
- Freedoom: licencia BSD (`app/src/main/assets/FREEDOOM-COPYING.txt`).
- Al incluir código GPL, si distribuyes el APK tienes que ofrecer también el código fuente.
