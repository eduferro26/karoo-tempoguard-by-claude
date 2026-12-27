# Tempo Guard

Extensión para el Hammerhead Karoo que te avisa cuando vas por encima de tu ritmo de fondo, con un límite para el llano y otro, algo más alto, para las subidas. Así no tienes que ir mirando la pantalla en cada repecho.

## Qué hace

- **Sabe en qué terreno estás.** Suaviza la pendiente del Karoo con una media de 10 s. Entra en **subida** cuando pasa del 3,5 % durante 25 s y sale cuando baja del 2,5 % durante otros 25 s; así no salta en cada cambio de pendiente. Con −3 % o menos está en **bajada**, y en bajada nunca avisa.
- **Compara con tu límite.** La métrica principal es la potencia (la media de 3 s del Karoo) o el pulso. Los límites son un % del FTP y de la FC máxima del perfil del Karoo:

  | Terreno | Potencia | Pulso |
  |---|---|---|
  | Llano | 76 % FTP | 80 % FC máx. |
  | Subida | 82 % FTP | 86 % FC máx. |

  Con un FTP de 262 W y una FC máx. de 195 salen 199 / 215 W y 156 / 168 ppm.
- **Subidas de ClimbER.** Dentro de una subida que detecta ClimbER, con ruta o sin ella, el terreno se queda en SUBIDA hasta la cima aunque haya un descanso. Si te desvías cuesta abajo, la pendiente manda y pasa a BAJADA.
- **Vigilar la otra métrica.** Si la principal es la potencia, el pulso también tiene su límite y, si lo pasa, avisa (y al revés). Se puede apagar desde los ajustes o pulsando dos veces su franja en la pantalla.
- **Sin potenciómetro** (o si deja de dar datos durante 5 s), pasa solo al pulso.
- **Pantalla de datos.** Ocupa una página entera, con el estilo Franjas de [Karoo Screens](https://github.com/eduferro26/karoo-screens-by-claude), o Cuadro si lo eliges en **Pantalla → Estilo**:
  - **Arriba, la métrica principal:** el número grande, su límite a la izquierda y el terreno a la derecha. Debajo, una barra verde, naranja y roja con el % del límite. Si te pasas, el número se pone rojo.
  - **Debajo, la vigilada:** igual, con **AVISO ON/OFF** a la derecha. Sin vigilar, la barra va en gris.
  - **Abajo:** pendiente, lo que falta a la cima (desnivel y distancia, de ClimbER), cadencia con su media, y segundos seguidos en rojo con el total de la actividad.
- **Aviso.** Si sigues en rojo 15 s mientras grabas la actividad, sale un aviso del tipo «Afloja: 224 W», con «Límite 215 W en subida» debajo, y suena un pitido doble. No se repite hasta que salgas del rojo.

## Instalar

1. Abre en el móvil el enlace de la última versión y compártelo con la app Hammerhead Companion:
   `https://github.com/eduferro26/karoo-tempoguard-by-claude/releases/latest/download/karoo-tempoguard.apk`
2. Comprueba que tu perfil del Karoo tiene el FTP y la FC máxima.
3. En el Karoo, edita un perfil, añade una página y pon el campo **Tempo Guard** ocupándola entera.

El Karoo avisa de las versiones nuevas por sí solo.

## Ajustes

Abre **Tempo Guard** desde el menú de apps del Karoo. La pantalla sigue el aspecto de los ajustes del propio Karoo, y cada cambio se aplica al momento, también en plena salida.

- **Métrica**: la principal (potencia o pulso) y si se vigila también la otra.
- **Terreno**: pendiente para entrar en subida, para salir de ella y para la bajada, y los segundos que tiene que mantenerse para cambiar.
- **Límites**: % del FTP y de la FC máx. en llano y en subida, con los W y ppm que suponen según tu perfil.
- **General**: el interruptor general de los avisos.
- **Avisos**: desde qué % del límite se pone amarillo, cuántos segundos en rojo antes de avisar y si suena.
- **Pantalla**: el estilo de la pantalla de datos, Franjas o Cuadro, eligiendo con una muestra de cada uno.
- **Gestionar**: restablecer la configuración.

Los números se escriben en un recuadro con el teclado numérico, como la FC máxima en los ajustes del Karoo; debajo se indica entre qué valores puede estar cada uno. **Restablecer configuración** vuelve a los valores de la tabla de arriba y al estilo Franjas, salvo el interruptor general.

## Interruptor general

En los ajustes, **General → Monitorear** enciende o apaga Tempo Guard entero, para las salidas en las que quieras ir a tope. Manda sobre todo. Con una actividad iniciada no se puede cambiar, porque el Karoo no deja abrir los ajustes de las extensiones.

Con los avisos apagados, la pantalla sigue sirviendo como pantalla de datos, con el mismo aspecto:
- en lugar del % del límite, las **zonas** de potencia y de pulso de tu perfil, como en Karoo Screens;
- a la izquierda, la **media** de la actividad en lugar del límite, y el número siempre en negro;
- **AVISO OFF** en la franja de abajo;
- abajo: pendiente, **ascenso**, cadencia con su media y **VAM** (media de 30 s del Karoo).

## Encender o apagar el aviso en marcha

Pulsa **dos veces** la franja de la métrica vigilada (la segunda). A la primera pulsación sale «¿Apagar aviso?»; si vuelves a pulsar en menos de 3 s, cambia y sale «Aviso OFF». Así un roce, con guantes, con lluvia o con el timbre de dos dedos, no lo apaga sin querer. Es el mismo ajuste que **Vigilar pulso** en los ajustes. Con el interruptor general apagado, la doble pulsación no cambia nada.

El SDK del Karoo no tiene un evento de pulsación para los campos: la franja lleva un `PendingIntent` de Android, que el Karoo 3 entrega al pulsarla.

## Cómo está organizado

| Archivo | Qué contiene |
|---|---|
| `GuardModel.kt` | La lógica, sin Android: terreno, límites, colores y cuándo avisar |
| `GuardEngine.kt` | Escucha los datos del Karoo, se los pasa al modelo y lanza los avisos |
| `GuardExtension.kt` | El servicio que arranca el Karoo y mantiene vivo el motor |
| `GuardDataType.kt` | La pantalla de datos, su dibujo y la pulsación en la franja vigilada |
| `GuardSettings.kt` | Guarda y lee los ajustes |
| `SettingsActivity.kt` | La pantalla de ajustes |
| `KarooComponents.kt` | Colores y piezas de las pantallas del Karoo (título, filas, selector, deslizador, volver), las mismas que en Karoo LightControl |

Los tests comprueban el modelo (histéresis, retraso del aviso, cambio a pulso, bajada, subidas de ClimbER, tiempo en rojo) y dibujan la pantalla de datos de día y de noche y cada página de ajustes a la escala del Karoo; las imágenes quedan en `app/build/capturas` y en el artefacto `capturas` de cada compilación.

Cada push a la rama por defecto publica una versión con `karoo-tempoguard.apk` y el `manifest.json` que lee el Karoo para actualizar.

La clave `app/sideload.keystore` es pública a propósito: solo sirve para que cada versión se instale encima de la anterior.

Las letras de la pantalla de datos son las de Karoo Screens, con licencia OFL: [Barlow Semi Condensed](https://github.com/jpt/barlow) en Franjas (`docs/LICENSE-barlow-semi-condensed`) y [Saira Condensed](https://github.com/Omnibus-Type/Saira) en Cuadro (`docs/LICENSE-saira-condensed`).
