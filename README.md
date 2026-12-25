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
- **Repechos.** En subida puedes pasarte hasta un 5 % (215 → 225 W) durante 30 s seguidos sin que cuente como rojo.
- **Vigilar la otra métrica.** Si la principal es la potencia, el pulso se muestra debajo y, si pasa su propio límite, también pone el campo en rojo y avisa (y al revés). Se puede apagar.
- **Sin potenciómetro** (o si deja de dar datos durante 5 s), pasa solo al pulso.
- **Campo de datos.** En una celda grande, `212 / 215 W · SUBIDA` y, debajo, la métrica secundaria; en una pequeña, solo la primera línea. Verde dentro del límite, amarillo desde el 95 % del límite, rojo por encima y gris en bajada.
- **Aviso.** Si sigues en rojo 15 s mientras grabas la actividad, sale un aviso del tipo «Afloja: 224 / 215 W en subida» y suena un pitido doble. No se repite hasta que salgas del rojo.

## Instalar

1. Abre en el móvil el enlace de la última versión y compártelo con la app Hammerhead Companion:
   `https://github.com/eduferro26/karoo-tempoguard-by-claude/releases/latest/download/karoo-tempoguard.apk`
2. Comprueba que tu perfil del Karoo tiene el FTP y la FC máxima.
3. En el Karoo, edita un perfil y añade el campo **Tempo Guard** a una página. Mejor en una celda que ocupe al menos un cuarto de la altura, para que se vea también la segunda línea.

El Karoo avisa de las versiones nuevas por sí solo.

## Ajustes

Abre **Tempo Guard** desde el menú de apps del Karoo. La pantalla sigue el aspecto de los ajustes del propio Karoo, y cada cambio se aplica al momento, también en plena salida.

- **Métrica**: la principal (potencia o pulso) y si se vigila también la otra.
- **Terreno**: pendiente para entrar en subida, para salir de ella y para la bajada, y los segundos que tiene que mantenerse para cambiar.
- **Límites**: % del FTP y de la FC máx. en llano y en subida, con los W y ppm que suponen según tu perfil, y el repecho (margen y duración).
- **Avisos**: desde qué % del límite se pone amarillo, cuántos segundos en rojo antes de avisar y si suena.

Los números se escriben en un recuadro con el teclado numérico, como la FC máxima en los ajustes del Karoo; debajo se indica entre qué valores puede estar cada uno. **Restablecer configuración** vuelve a los valores de la tabla de arriba.

## Cómo está organizado

| Archivo | Qué contiene |
|---|---|
| `GuardModel.kt` | La lógica, sin Android: terreno, límites, colores y cuándo avisar |
| `GuardEngine.kt` | Escucha los datos del Karoo, se los pasa al modelo y lanza los avisos |
| `GuardExtension.kt` | El servicio que arranca el Karoo y mantiene vivo el motor |
| `GuardDataType.kt` | El campo de datos y su dibujo |
| `GuardSettings.kt` | Guarda y lee los ajustes |
| `SettingsActivity.kt` | La pantalla de ajustes |
| `KarooComponents.kt` | Colores y piezas de las pantallas del Karoo (título, filas, selector, deslizador, volver), las mismas que en Karoo LightControl |

Los tests comprueban el modelo (histéresis, retraso del aviso, cambio a pulso, bajada, repechos) y dibujan el campo de día y de noche y cada página de ajustes a la escala del Karoo; las imágenes quedan en `app/build/capturas` y en el artefacto `capturas` de cada compilación.

Cada push a la rama por defecto publica una versión con `karoo-tempoguard.apk` y el `manifest.json` que lee el Karoo para actualizar.

La clave `app/sideload.keystore` es pública a propósito: solo sirve para que cada versión se instale encima de la anterior.
