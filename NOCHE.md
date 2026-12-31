# Noche · Lawnchair OneUI

Rama local `local/oneui-dock-noche`. Referencia visual de One UI proporcionada por el usuario. Prueba sobre el teléfono por ADB con instalación -r, sin borrar datos. El fondo Samsung sigue en manos del usuario. Comparación estática pendiente.

## Base instalada 02:17

Se retiraron las sondas temporales de foco y las tres miniaturas de diagnóstico del caché privado. Se conservó el trabajo local preexistente en el primer commit de esta rama como punto de comparación. Las lecturas del dock se separaron de las del cajón en Hotseat y en la selección del material. Actualización aceptada y pruebas unitarias de la variante ejecutadas. El dock conserva Frosty 100, cajón 15. Instalación limpia pendiente. [Inicio](Noche-evidencia/base.png).

El sistema respondió Blur supported on device: false, Blur enabled: false. La API devolvió false en Lawnchair con ahorro apagado. El servicio de capas de Samsung se identifica como activo. La prueba directa de archivo de sistema, peekDrawable y getDrawable mostró la foto aplicada. La vista descartaba todo servicio de fondo antes de invocar getDrawable. El aviso sobre null describía el campo interno. La capa tintada por sí sola FALLA.

La prueba anterior de leave-behind FALLA. El rectángulo persistió y el cambio se revirtió. El callback de FolderIcon oculta el preview tras dibujar los hijos. La capa hija de vidrio requiere una prueba aislada. Panel abierto y dock se evalúan por separado.

## Imagen del sistema y Frosty

Base aa3cde49f2. Primera lectura en dos pasadas FALLA. La segunda lectura se sustituyó por una sola decodificación en el ejecutor de trabajo. ID 187 antes y después. Muestra de 540 × 1170, radio GPU 84.375 px. Se aprecian los relieves del coche fuera de la superficie y se difuminan dentro. Se eliminó la traza temporal. No hay captura de apps ni lectura al recuperar foco. La imagen no representa el movimiento del servicio de capas.

[Antes](Noche-evidencia/base.png) · [Control fallido](Noche-evidencia/fondo.png) · [Después](Noche-evidencia/once.png) · [Medición](Noche-evidencia/lectura.txt)

## C · geometría del dock

El mirror ocupaba 1080 × 541 y el tinte 1080 × 491. Tras ajustar límites en Hotseat, el mirror mide 1050 × 491 en [15,0,1065,491] y el widget 1004 × 180 en [38,0,1042,180]. [Antes](Noche-evidencia/once.png) · [Después](Noche-evidencia/forma.png). La barra aún tiene doble fondo y el radio exterior requiere ajuste.

## Barra sobre el material

Base fbbc101a93. Las imágenes de decoración image_back, image_back2 y shortcut_background del proveedor Pixel Search se probaron fuera de la composición. [Antes](Noche-evidencia/forma.png) · [Después](Noche-evidencia/barra.png). Desaparece el contorno doble, permanecen visibles los botones. Contraste sobre colores similares y acciones individuales pendientes.

## A · rectángulo en el icono de origen

Base d747d36f11. FolderIcon.setIconVisible usa una bandera interna que dispatchDraw consulta después de super.dispatchDraw. El hijo de material ya había pintado. Al omitir únicamente ese hijo cuando la bandera está apagada, el bloque gris desapareció. Se conserva la llamada original al leave-behind y la visibilidad del contenedor. [Con capa](Noche-evidencia/panel-base.png) · [Sin capa](Noche-evidencia/control-a-abierta.png). PASA la prueba estable. Transiciones pendientes.

## Corrección QSB · 30 dic

Se retiró el diagnóstico incompleto de `OneUiFolder.java`; no quedan receptores, logs ni aisladores temporales. También se revirtió el ocultamiento de `image_back`, `image_back2` y `shortcut_background` en `QsbWidgetHostView`: esas capas se ponían a alpha 0 durante `onLayout`, eliminando el fondo y el contraste de la píldora Pixel Search. El cambio conserva intactos los botones y sus acciones.

`testLawnWithQuickstepOneuiDebugUnitTest` y `assembleLawnWithQuickstepOneuiDebug` pasan (APK: `build/outputs/apk/lawnWithQuickstepOneui/debug/Lawnchair.16.Dev.(e8d3da0).oneui.debug.apk`). La instalación y capturas posteriores son **NO VERIFICADO** porque `adb devices` quedó vacío y el endpoint inalámbrico no respondió. No se pudo confirmar visualmente el blur del dock ni el rectángulo gris en esta sesión.

Pendientes explícitos: prueba con otro fondo y animaciones. El blur de widgets, iconos y dock con carpeta abierta aún no se ha modificado ni verificado.

## Ajuste final del dock · 30 dic

Se redujo a 45 px el hueco entre la píldora QSB y la banda de iconos conservando la posición del contenedor de iconos. El tinte del overlay ahora parte de `mGlassColor` dinámico y aplica una corrección cálida proporcional, sin color fijo. No se modificaron Pixel Search, blur ni carpetas.

APK instalado con `adb install -r`, sin borrar datos. Captura final: `~/Desktop/lawnchair-final.png`. La barra recibió interacción y abrió Pixel Search; el foco regresó al launcher tras relanzarlo. **PASA** compilación, instalación y ajuste visual del hueco/tinte. La evidencia de animación de carpetas del anexo sigue pendiente y no se marca como PASA.

## Anexos de geometría y animación · 30 dic

Se añadió lectura del radio interpolado de `PathWrapper` para que `OneUiFolder` use el mismo radio del reveal en recorte, material, velo y outline, en lugar de saltar a un radio fijo al final. También se ajustó la rama inferior de QSB para acercarla a los iconos sin mover la banda de iconos. La compilación fue exitosa y el APK se instaló por USB.

La primera grabación quedó bloqueada. En la prueba manual posterior se revisaron 414 cuadros de cuatro ciclos con las esquinas redondeadas, incluido el estado abierto (ba90658abc). El cierre interrumpido y los 20 ciclos siguen pendientes.

## Posición de la barra

En Dock, debajo de la posición de búsqueda, se verificó el control de desplazamiento con la barra encima de los iconos. En la pantalla de 1080 px de ancho, a 36 dp quedaron 22 px libres entre la píldora y los iconos. El título incluye temporalmente la hora de configuración del build. La evidencia visual se conserva localmente.
