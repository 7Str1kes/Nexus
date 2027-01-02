# Changelog

Todas las versiones siguen [Semantic Versioning](https://semver.org/lang/es/). Las etiquetas de git llevan prefijo `v` (`v2.0.0`), que es la versión que se pide a JitPack.

## [2.12.0] — 2027-01-02

### Añadido

- **`DatabaseTransfer`** (`nexus-storage`) y **`copy-from`** en `database.yml`: pasa los datos de una base de datos a otra al arrancar (SQLite o H2 ↔ MySQL, MariaDB o PostgreSQL). `copyIfRequested(settings, pool, dataFolder)` se llama con las tablas ya creadas y antes de leer nada; copia las tablas y columnas que tienen las dos (sin las de versión de esquema), en una transacción, solo si todas las de destino están vacías (avisa de las tablas con filas que el destino no tiene, `Report.leftOut()`), y coloca los contadores de `id` de PostgreSQL y H2. Un `copy-from` mal puesto o un fallo detienen el arranque del plugin. `copy(origen, tipo, destino, tipo)` hace la copia entre dos `DataSource`.
- **`DatabaseSettings.copyFrom()`** y **`DatabaseSettings.localFile(dataFolder)`**: la base de datos de `copy-from` y el archivo de SQLite o H2 de los ajustes.
- **`PermissionValues`** (`utils`): lee secciones `permiso: valor` (`keys`, `ints`, `doubles`) uniendo las claves que Bukkit parte por los puntos (`group.vip: 2` se guardaba como `group` → `vip` y `getKeys(false)` solo daba `group`), y `highest(jugador, valores, porDefecto)` devuelve el mayor que tenga.

## [2.11.0] — 2026-12-30

### Añadido

- **`AddressKeys`** (`utils`): una clave por conexión para límites como "una cuenta por IP", sin guardar IPs. `of(player)`, `of(InetSocketAddress)` y `of(InetAddress)` devuelven el SHA-256 de la dirección (IPv4 entera, IPv6 por sus primeros 64 bits, el bloque de una casa), o vacío si la dirección no es pública; `isPublic(address)` dice si lo es (no loopback, LAN, enlace local, CGNAT 100.64/10 ni fc00::/7). Una dirección no pública es lo que ve un servidor tras un proxy sin reenvío de IPs, y daría a todos la misma clave.

## [2.10.0] — 2026-12-30

### Añadido

- **`MythicMobsHook`** (`hooks.mythicmobs`): `isPresent()`, `isAvailable()`, `mobType(entity)` (el nombre interno del mob de MythicMobs, o vacío) e `isMythicMob(entity)`. Llega a MythicMobs 5 por reflexión, así que el plugin no lo necesita para compilar ni para arrancar; si falta o su API cambió, todo responde "no es un mob de MythicMobs".
- **`BlockMarks`** (`utils`): recuerda durante un tiempo algo que pasó a bloques sueltos ("lo colocó un jugador") en los datos persistentes de cada chunk, con `mark`, `has`, `at`, `forget`, `start` y `stop`. Escribe los chunks cambiados cada 30 s y al descargarse, y guarda como mucho 4096 marcas por chunk. Usa el mismo formato que el `BlockTracker` de GL-Jobs.
- **`MenuConfig.put(botones, ruta, jugador, alClicar, pares)`**: coloca un ítem en todos sus huecos construido para un jugador (con PlaceholderAPI, como `builder(ruta, jugador, listas, pares)`), con un clic que recibe el `InventoryClickEvent`. No coloca nada si el ítem falta, está apagado o no tiene hueco.

## [2.9.0] — 2026-12-29

### Añadido

- **`tooltip-style`** en los ítems de menú (`MenuConfig`) y **`ButtonBuilder.tooltipStyle(clave)`**: el estilo del cuadro de descripción del ítem, como el `tooltip_style` de DeluxeMenus (`minecraft:legendary` con un paquete de recursos que lo dibuje). En servidores sin esa API se ignora.
- **`MenuConfig.builder(ruta, jugador, listas, pares)`**: un ítem para un jugador concreto. Una línea del lore que es exactamente una de las claves de `listas` (como `{rewards}`) se convierte en varias líneas, y con PlaceholderAPI el nombre y el lore resuelven sus marcadores para ese jugador después de los tokens (`%plugin_nivel_{id}%`).
- **`MenuSupport.title(config, jugador, porDefecto, pares)`** y **`MenuSupport.legacyTitle(jugador, título)`**: el título de un menú con PlaceholderAPI del jugador; el segundo para títulos que no salen de `title` (uno por página, por ejemplo).
- **`amount` con marcadores** en los ítems de menú: `amount: "{level}"` toma el valor del token (un texto que no es un número da 1).
- **`Period` trimestral**: `quarter` / `quarterly` (`Period.Kind.QUARTER`), hasta el 1 de enero, abril, julio u octubre. Sirve también en `[limit]`.

### Cambiado

- **`skull-owner` / `ItemBuilder.setSkullOwner(nombre)`** pone el perfil completo (con la skin) cuando el jugador está conectado o el servidor ya lo conoce, como hace DeluxeMenus con `head-<nombre>`. Antes solo ponía el nombre y la cabeza salía sin la skin del jugador (o con la textura equivocada en modelos de un paquete de recursos).

## [2.8.0] — 2026-12-28

### Añadido

- **Idiomas por carpeta y por jugador** (`modules/lang`): `Languages` (los idiomas de un plugin según `lang` de `config.yml`: un código o `player`), `LocalizedFile` (un archivo en varios idiomas: `LocalizedFile.messages` para `lang/lang_<código>.yml` y `LocalizedFile.inFolder` para menús), `PlayerLanguages` (los idiomas que quiere un jugador: el de GL-Settings si está, si no el de su cliente) y `LanguageMigration` (mueve un `language.yml` antiguo a `lang/` con su idioma detectado y escribe ese `lang` en `config.yml`; coloca los menús en `menus/` con un idioma fijo y en `menus/<código>/` con `player`, moviéndolos al cambiar).
- **`LanguageFile(LocalizedFile, TextFormat)`**: cada mensaje sale en el idioma de quien lo recibe. Nuevos `raw(viewer, key)`, `raw(viewer, key, fallback)`, `rawList(viewer, key)`, `component(viewer, key, ...)`, `prefix(viewer)`, `fileFor(viewer)` y `getLocalized()`.
- **`CommandManager.messages(Function, Function)`** y `getNoPermissionMessage(sender)` / `getPlayersOnlyMessage(sender)`: los textos de "sin permiso" y "solo jugadores" por remitente. `LanguageFile.applyTo` los usa.
- **`ConfigFile(plugin, carpeta, archivo, rutaEnElJar)`** y `load(carpeta, archivo, rutaEnElJar)`: un archivo del disco cuya copia del jar (la que se copia si falta y contra la que se resuelven las claves) está en otra ruta.
- **`ConfigSet.track(LocalizedFile)`** y `track(Languages)`: `all()` incluye la copia de cada idioma y `reload()` vuelve a leer los idiomas antes que ellas.
- **`LanguageFile.broadcast(clave, Function<CommandSender, Object[]>)`**: un anuncio con valores calculados para cada receptor, para que las palabras que salen del propio archivo de idioma (como "nadie") vayan en el idioma de quien lo lee.

### Cambiado

- `LanguageFile.broadcast` envía a cada jugador con `send`, en su idioma (antes renderizaba una sola vez sin PlaceholderAPI).
- `MenuSupport.prompt` pregunta en el idioma del jugador.

## [2.7.0] — 2026-12-25

### Añadido

- **`CC.legacyAsMiniMessage(texto)`**: reescribe un texto con códigos legacy (`&`, `§`, hex) en MiniMessage que se ve igual que con `CC.component`, para meter en una plantilla MiniMessage textos que llegan de otros plugins o de ítems. A diferencia de `legacyToMiniMessage`, un color cierra los formatos anteriores, también los de la plantilla (como en legacy); el texto se cierra al final, así que ni sus formatos ni sus colores pasan al resto de la plantilla (un código de reset sí la reinicia, como en legacy), y `<` y `\` se escapan.
- **`CC.neutralizeTags(texto)`** (y su versión para componentes) y **`CC.legacyInputAsMiniMessage(texto)`**: rompen las etiquetas estándar de MiniMessage de un texto que escribió un jugador con un carácter invisible (U+200C, ancho 0 en el juego) tras su `<`, para que ningún plugin que vuelva a leer el mensaje como MiniMessage (Nexo lo hace para pintar sus glifos) pueda convertir en etiqueta real lo que se mostró como texto: un color o un clic que ejecuta un comando. Los glifos y las etiquetas que no son de MiniMessage quedan igual.
- **`Placeholders.papiMiniMessage(jugador, texto)`**: resuelve PlaceholderAPI en un texto MiniMessage metiendo cada valor con `CC.legacyAsMiniMessage`, así los prefijos de rango y los nicks en códigos legacy se ven como en legacy y ningún valor puede añadir etiquetas.
- **Borde e interior de colores distintos**: `Menu.setInnerFiller(item)` y `MenuConfig.innerFiller()` (la sección `inner-filler`). Con ella, el relleno de `setFiller` solo cubre el anillo exterior del menú (primera y última fila, primera y última columna) y el relleno interior el resto; sin ella todo sigue igual. `ConfirmMenu.fromConfig` también lee `inner-filler` (`Builder.innerFiller`).
- **`CC.migrateToMiniMessage(texto)`** y **`ConfigMigrator.textsToMiniMessage(sección, rutas...)`**: el paso de migración que pasa los archivos de un plugin de códigos legacy a MiniMessage sin cambiar cómo se ven (un color cierra los formatos anteriores, `&r` pasa a `<reset>`, los formatos abiertos se cierran al final y `<` y `\` se escapan; un `#RRGGBB` suelto se deja igual, porque en un archivo suele ser un ajuste de color), con etiquetas limpias (`<green>`, `<#RRGGBB>`) para que el archivo quede como uno escrito a mano. `textsToMiniMessage` recorre los textos y las listas de textos de las rutas dadas (o de toda la sección) y devuelve cuántos cambió.

### Cambiado

- **`CC.escapeMiniMessage`** y **`CC.componentOfUserInput`** rompen también las etiquetas con `CC.neutralizeTags`: lo que escribe un jugador se ve igual y ya no se puede activar aunque otro plugin relea el mensaje.

## [2.6.0] — 2026-12-23

### Añadido

- **`DatabaseSettings.as(tipo)`**: los mismos ajustes de `database.yml` leídos para otro motor, para un comando que copia los datos del motor configurado a otro distinto.
- **`JdbcParameters`**: `sanitize` quita de los parámetros extra de la URL las opciones del driver que permiten ejecutar código o leer archivos del servidor (`autoDeserialize`, `allowLoadLocalInfile`, `queryInterceptors`...) y las que ya pone `database.yml` (como `useSSL`), avisando de cada una; `requireHost` y `requireDatabase` rechazan un host o un nombre de base de datos con sintaxis de URL.
- **`postgresql.extra-parameters`** en `database.yml`, igual que `mysql.extra-parameters`.

### Cambiado

- **`DatabaseSettings.openPool`** pasa `mysql.extra-parameters` y `postgresql.extra-parameters` por `JdbcParameters` y valida el host y el nombre de la base de datos; un valor rechazado lanza `IllegalArgumentException`, y `failure(e)` dice cuál arreglar.
- **`ConnectionHints`**: el aviso de MySQL 8 sin TLS nombra `use-ssl`, la clave actual.

## [2.5.0] — 2026-12-23

Versión menor: todo es nuevo o compatible. Recoge lo que repetían los plugins según la auditoría de diciembre.

### Añadido

- **Apagar ítems de los menús** (`MenuConfig.isDisabled`): un ítem, el relleno o la sección `extra` se apagan dándoles un valor que no es una sección (`none`, `false`, `off`) o con `enabled: false`. Antes, borrar un ítem del archivo del servidor no lo quitaba, porque se leía del jar. `has`, `slot`, `slots`, `put`, `putGated`, `putExtras`, `pageControls` y `filler` lo respetan.
- **Relleno automático**: `Menu.setFiller(item)` pinta el relleno después de cada `render()` en los huecos sin botón, salvo `fillerSkips()` (contenido de las listas, huecos de depósito). `MenuConfig.filler()` lee la sección `filler`.
- **`ConfirmMenu.fromConfig`**: el diálogo desde un YAML (o desde una sección de otro menú, con `fromConfig(..., raíz, ...)`) (`title`, `size`, `filler`, `items.display/confirm/cancel` con `slot` o `slots`, `extra`), con `Builder.button(huecos, ítem, acción)` para botones que no deciden (ver el contenido), `Builder.onConfirm`, `onCancel`, `onClosed` (cerrar sin decidir, si no es lo mismo que cancelar), `display(item)` y `filler`.
- **`MenuConfigUtils.parseSlots(section, path, onInvalid)`**: avisa de lo que no es un hueco.
- **`Players.knownLookup(io)`** (solo jugadores que ya entraron), **`Players.resolveNameOrUuid(input, io)`** y **`Players.parseUuid`**.
- **`DateFormats`**: formatos de fecha de la configuración como `DateTimeFormatter` con zona (y, si hace falta, idioma para los nombres de meses y días).
- **`ShortIds`**: códigos cortos legibles (`next`, `parse`).
- **`ItemNames`**: nombre de un ítem en MiniMessage o en texto plano.
- **`StoredInventorySessions`** y **`StoredInventoryRepository`** (`modules.inventory`): inventarios de base de datos compartidos, con bloqueo entre servidores y guardado en el tick siguiente a cada cambio. Salen de GL-Vaults.
- **`ExchangeWindow`** y **`ExchangeWindowListener`** (`modules.exchange`): ventana de intercambio entre dos jugadores que mueve los objetos ella misma. Sale de GL-Trade.
- **`HttpJson`**: llamadas a APIs JSON con `java.net.http`.
- **`LanguageFile.legacyText(viewer, texto|líneas, pares...)`**: un texto ya conocido (una línea de menú) en cadena legacy con `§`, para APIs que aún piden cadenas. **`LanguageFile.broadcastTo(permiso, clave, pares...)`**: un anuncio solo para quien tiene un permiso (y la consola). **`LanguageFile.broadcastLines(clave, pares...)`**: un anuncio de una o varias líneas para todos.
- **`VaultEconomy.canAfford(jugador, coste)`** y **`charge(jugador, coste)`**: costes que son gratis sin economía o si no son positivos (lo que hacían los `EconomyManager` de GL-Generators, GL-Islands, GL-Marriage y GL-Sellwands).
- **`JdbcTuning.pool(tipo, ajuste)`**: ajustes del pool que el plugin lee de su archivo (conexiones en espera, tiempos, detección de fugas) aplicados por `DatabaseSettings.openPool`.
- **`JdbcTuning`** y **`DatabaseSettings.openPool(carpeta, tuning)`**: parámetros de URL y propiedades del driver propias de un plugin por backend, para que uno que pasa a Nexus se conecte igual que antes (H2 en modo PostgreSQL, el `busy_timeout` de SQLite...).
- **`DatabaseMigrations`** (`nexus-storage`): pasos de `ConfigMigrator` que llevan un `database.yml` antiguo al formato común: `fromSettingsLayout` (`settings.mysql.ip-address`, `auth.username`, Mongo `MANUAL`...) y `fromFlatLayout` (`mysql.useSSL`, Mongo con `host` y `auth`), sin perder valores. `mongoUri` construye la URI con usuario y contraseña codificados.
- **`PacketBus`** (`nexus-network`): la conexión a Redis, su canal y los paquetes firmados en un objeto (`connect`, `subscribe`, `publish`, `close`), con lo que hacía a mano el `RedisService` de cada plugin. Un mensaje falsificado o ilegible se registra y nunca llega al plugin.
- **`MenuMigrations`**: pasos de `ConfigMigrator` para llevar un menú antiguo al formato común: `fillerToSection` (`filler-material`, `fill-item`… a una sección `filler`), `keepWithoutFiller` (`filler: none` en los servidores que no tenían relleno) y `moveToItems` (botones de la raíz o de `buttons` a `items`).
- **`ButtonBuilder.texture(base64)`** y la clave **`texture`** de los ítems de `MenuConfig`: una cabeza con la piel de un valor Base64 (el `basehead-` de DeluxeMenus). Sale de GL-AuctionHouse.

### Cambiado

- **`StorageDefaults`** tiene `fileFolder` y `withFileFolder(carpeta)`: la carpeta de los archivos de SQLite y H2 (`data` por defecto; `""` para la carpeta del plugin, donde los tenían los plugins antiguos). El constructor de cuatro valores y `of` siguen igual.
- **`DatabaseSettings.openPool`** usa esa carpeta, añade `mysql.extra-parameters` a la URL de MySQL y MariaDB, y `postgresql.use-ssl` (si está puesto) a la de PostgreSQL.
- **`Placeholders.apply`**: un valor `null` se escribe vacío, no `null`.
- **`MenuConfigUtils.parseSlots`** acepta textos con varios huecos o rangos separados por comas (`"10-16, 19-25"`); antes los descartaba en silencio y el menú usaba todas las filas menos la última.
- **`MenuSupport.slots`** lee el valor del jar si el archivo del servidor no lo tiene, y avisa una vez en consola de lo que no entiende, de los huecos fuera del menú y de un valor sin ningún hueco útil.
- **`ConfirmMenu`** no coloca el botón de confirmar o cancelar si no tiene ítem.
- **`InventoryUtils.hasSpace(Inventory, ItemStack)`** y **`hasSpace(Inventory, List)`** solo cuentan los huecos que llena `addItem` (`getStorageContents()`). Antes contaban la armadura y la mano izquierda de un jugador: con el inventario lleno y sin armadura decían que había hueco, y lo que no cabía acababa en el suelo. La de un ítem acepta además pilas de más de un stack.
- El Javadoc de **`ItemText`** y su sección de `DOCUMENTATION.md` avisan de que no guarda la cantidad y remiten a `ItemCodec`.

### Corregido

- **`ConfigFile.set`** y **`createSection`** escriben siempre en el archivo del servidor. Desde 2.0.0, `set("a.b", v)` en un archivo sin la sección `a` que el jar sí trae escribía en la copia del jar (porque Bukkit recorre la ruta con `getConfigurationSection`, que la toma prestada del jar) y el valor no llegaba al disco. Afectaba a las migraciones que crean secciones nuevas (por ejemplo `DatabaseMigrations.fromSettingsLayout`) y a cualquier escritura así.
- Los pasos de **`ConfigMigrator`** ven solo el archivo del servidor: una sección que el archivo no tiene es `null`, no la del jar.

## [2.4.0] — 2026-11-29

Versión menor: todo es nuevo o compatible.

### Añadido

- **`DiscordWebhook`** (`utils`): un mensaje de webhook de Discord leído de un YAML (`read`), con contenido, un embed (título, descripción, color, autor, miniatura, imagen, campos, pie y marca de tiempo) y las menciones que avisan (`users` y `roles` por defecto, nunca `@everyone` si no se pide). Sustituye placeholders, construye el JSON con Gson (los valores no pueden romperlo), corta los textos a los límites de Discord y envía con `java.net.http` en el ejecutor que se le da (`send`). `payload` devuelve el JSON y `escape` escapa el markdown de Discord en un valor.

## [2.3.0] — 2026-11-24

Versión menor: todo es nuevo o compatible.

### Añadido

- **`CenteredText`** (`utils`): centra líneas en el chat poniendo espacios delante, con el ancho en píxeles de cada carácter de la fuente por defecto. Acepta códigos `&` y MiniMessage mezclados, no mide las etiquetas ni lo que llevan dentro, y cuenta la negrita un píxel más ancha. Mide igual que el `centerMessage` de ExyliaCommons. También `width` para medir una línea.

## [2.2.0] — 2026-11-24

Versión menor: todo es nuevo o compatible.

### Añadido

- **`DepositMenu`** (`modules.menu.extra`): base de los menús en los que el jugador mete ítems, como reponer una tienda o entregar un pedido. Cada menú solo dice qué acepta (`accepts`), qué botones tiene (`buttons`) y qué hace con lo depositado (`deposit`). La base se encarga de:
  - leer los huecos de depósito y no vaciarlos nunca al redibujar; los botones no pueden caer en ellos;
  - aceptar solo lo que admite `accepts`, también con teclas numéricas, arrastres y shift-clic desde el inventario, que además solo llena huecos de depósito; los bundles y la clonación de creativo se rechazan;
  - redibujarse en el tick siguiente a cada cambio;
  - al cerrar o con `finish`, sacar del menú, una sola vez, todo lo que no sea un botón, aunque no esté en un hueco de depósito, antes de entregarlo; devolver lo que no se use; y devolverlo todo si el jugador se está desconectando.
- **`Menu.onPlayerInventoryClick`**: los clics en el inventario del jugador mientras el menú está abierto, que `MenuListener` antes ignoraba.

### Cambiado

- **`InventoryUtils.giveOrDrop`** tira lo que no cabe en pilas del tamaño del ítem; antes podía soltar una sola pila de más de 64.

## [2.1.0] — 2026-11-21

Versión menor: todo es nuevo o compatible. Recoge el código que los plugins GL tenían duplicado.

### Añadido

- **Ciclo de vida.** `Steps` (pasos protegidos de arranque y apagado, con `Dueño#paso` en el registro), `ConfigSet` (base del `ConfigManager`: `track`, `all` y `reload`) y `ConfigFiles` (`checkVersions` y `validateAll` sobre todos los archivos).
- **Comandos.**
  - `SubCommand.filter` y `join`, y `Completions` para usarlos fuera de un subcomando.
  - `HelpSubCommand`: ayuda por líneas de `language.yml` (con las de admin aparte) o por listado de subcomandos con permiso; `describedAs` para su uso y descripción.
- **Acciones y condiciones.**
  - `ActionRunner`: listas completas con `server`, `perm-command`, `wait`, `random`, `block-until-done` y las comprobaciones `permission`, `chance`, `item`, `take`, `if`, `limit` y `cost`, que se comprueban en bloque antes de cobrar nada. Tipos propios con `register`.
  - `UsageLimits` y `YamlUsageLimits` para los usos de `[limit]`.
  - `Condition`, `Period` y `Schedule` (horarios por días, horas y día o noche del mundo).
- **Jugadores.** `PlayerCache<T>`: datos de los jugadores conectados, con cargas que se descartan si el jugador ya salió, y `update` para cambiarlos sin cargarlos.
- **Utilidades.**
  - `Cooldowns` (esperas por jugador y clave, también de duración fija).
  - `Colors` (hexadecimal, nombres de MiniMessage, de Bukkit o una paleta propia) y `FireworkSpec` (leer de la configuración y lanzar).
  - `Amounts` (`1.5k`, `2m`), `TimeZones`, `Position` (ubicación por nombre de mundo) y `EntityVisibility`.
  - `ItemText` (un ítem en una columna de texto).
- **Menús.** `MenuSupport`: título, huecos, iconos con nombre y lore del archivo, pares de placeholders y petición por chat con mensaje de cancelación.
- **WorldGuard.** `WorldGuardHook` (`regionsAt`, `inAny`, `state`, `denied`, `canBuild`), que solo toca clases de WorldGuard si está activo; el plugin no necesita WorldGuard para compilar.
- **`nexus-storage`.** `StorageDefaults` y `DatabaseSettings`: leen el `database.yml` común de los plugins GL, abren el pool SQL o Mongo y explican el fallo de conexión.

### Cambiado

- **`LanguageFile` aplica PlaceholderAPI a la plantilla antes de meter los valores.** Un texto escrito por un jugador o un administrador que llegue como valor se muestra tal cual. Un plugin que pasara a propósito un valor con `%placeholders%` para que se resolviera tiene que resolverlo antes.

## [2.0.0] — 2026-10-31

Versión mayor: cambian las coordenadas y algunas firmas. Los plugins GL se migran en bloque; para un plugin externo basta con los pasos de "Migración desde 1.x".

### Cambios incompatibles

- **Coordenadas.** El proyecto se divide en tres módulos: `com.github.7Str1kes.Nexus:nexus-core`, `nexus-storage` y `nexus-network`. Las coordenadas antiguas (`org.glstudio:Nexus:1.0-SNAPSHOT` en Maven local, `com.github.7Str1kes:Nexus` en JitPack) ya no se publican.
- **Build.** Se pasa a Gradle con Kotlin DSL y version catalog, y Paper API pasa a `1.21.11-R0.1-SNAPSHOT`.
- **`Nexus.init(plugin)` ya no imprime el banner.** El plugin llama a `LoggerUtils.sendEnable(plugin)` al terminar su arranque, y `Nexus.shutdown(plugin)` imprime el de apagado. Así no salen banners duplicados ni un "enabled" de un arranque que luego falla.
- **`NexusAPI`.** Se eliminan `getTasks()`, `getDurationParser()`, `getFormatUtils()`, `getLocationUtils()` y `getLoggerUtils()`, que devolvían instancias de clases cuyos métodos son estáticos; ningún plugin GL los usaba.
- **`DynamicCommand`.** El constructor pasa a ser `DynamicCommand(CommandManager, Command)`. Es una clase interna del registro de comandos.
- **Incompatibilidades binarias** (el código fuente compila igual, pero un plugin compilado contra 1.x debe recompilarse):
  - `CommandManager.register(Command)` devuelve `boolean`.
  - `Placeholders.applyWithPapi` recibe `OfflinePlayer`.
  - `CC`, `LoggerUtils`, `InventoryUtils`, `DurationParser` y `FormatUtils` son `final` con constructor privado.

### Añadido

- **Ciclo de vida y diagnóstico.**
  - `Nexus.shutdown`/`isInitialized`, y `LoggerUtils.configure` con prefijo por plugin y banners de una sola vez.
  - `Diagnostics`: cadena de causas, causa raíz y SQLState.
  - `Futures.log`/`guard`, que registran el fallo sin tragarlo.
- **Concurrencia.**
  - `NexusExecutors` (pools con nombre, escritores ordenados, scheduler, apagado con drenaje).
  - `PersistenceQueue`.
  - `Tasks.mainThread()` y `Tasks.hop(future)`, y variantes de `Tasks` que devuelven `BukkitTask`.
- **Comandos.**
  - `CommandManager.registerAll`, `unregister` y `unregisterAll`, que retiran los comandos del `CommandMap` de Bukkit.
  - `bind(PluginCommand, Command)`, formato de texto y mensajes por manager, y aviso cuando una etiqueta ya está ocupada.
  - `CommandGroup`/`SubCommand` con contexto, alias, permisos por subcomando y tab-complete filtrado.
- **Configuración.**
  - `ConfigFile.resolved()` (`ResolvedConfig`: archivo, luego jar, luego valor por defecto).
  - En `ConfigFile`: `config-version` con `checkVersion` (un archivo antiguo se actualiza solo: cambia su línea de versión y conserva valores, comentarios y formato), `unknownKeys`/`missingKeys`, `saveAtomically`, `validate` y `bundled`.
  - `ConfigMigrator`, `ConfigProblems`, `YamlFiles` (escritura atómica) y `KeyStyle`.
- **Idioma.** `LanguageFile` (prefijo, claves con respaldo en el jar, MiniMessage o legacy, PlaceholderAPI opcional, listas, action bar, broadcast). `Placeholders.apply(text, Object... pairs)` en una sola pasada.
- **Menús.**
  - `MenuConfig`: título, tamaño, ítems, `slots`, botones condicionados, extras y controles de página.
  - `ButtonPresets` y `AsyncPaginatedMenu`.
  - Nombre y lore en MiniMessage en `ItemBuilder`/`ButtonBuilder`.
  - Antirrebote de clics por menú.
- **Entrada por chat.** `ChatInputManager.request(player)` con palabras de cancelación, tiempo límite, cierre de inventario y recorte. Lee `originalMessage()`.
- **Ítems.**
  - `ItemCodec`: formato binario de Paper `v2:`/`v2z:`, lectura de los formatos antiguos y distinción entre vacío y corrupto.
  - `InventoryUtils.give`/`giveOrDrop` con `GiveResult`.
- **Duraciones.** `DurationParser.tryParse` (estricto) y `DurationFormat` (compacto, reloj, "hace", patrón).
- **Registros y efectos.** `Registries` (sonidos, partículas, efectos, encantamientos, entidades, atributos y materiales por clave), `SoundSpec` y `ParticleSpec`.
- **Jugadores y eventos.** `Players`/`PlayerRef` (resolución de nombres, vanish, visibilidad) y `EventUtils.call`/`callAndExplain` (con el mensaje fijo o leído después de lanzar el evento).
- **Acciones.** `ActionLine` y `ActionRegistry` (`[console]`, `[player]`, `[message]`, `[broadcast]`, `[actionbar]`, `[title]`, `[sound]`).
- **Integraciones opcionales.** `VaultEconomy`/`EconomyResult` (sin tocar clases de Vault si no está instalado), `NexusExpansion` y `PlaceholderHooks`.
- **Proxy.** `ProxyMessenger` (conexión a otro servidor y lista de servidores por el canal BungeeCord).
- **`nexus-storage`.**
  - `DatabaseType`, `PoolOptions` y `DataSources` (Hikari con URLs de MySQL, MariaDB, PostgreSQL, SQLite y H2; `closeH2` para cerrar H2 con `SHUTDOWN`).
  - `SqlDialect` (upsert/replace por motor) y `Schema` (columnas e índices idempotentes, tabla de versión).
  - `Jdbc`, `ConnectionHints`, `MongoConnector` y `StorageException`.
- **`nexus-network`.**
  - `NetworkPacket`/`TrackedPacket`/`AbstractPacket`, `PacketCodec` (HMAC-SHA256, comparación en tiempo constante) y `PacketDeduplicator`.
  - `NetworkSettings` (claves kebab o UPPER_SNAKE, `${VARIABLE}`; `fromConfig` recurre al jar clave a clave) y `RedisConnector` (rechaza Redis sin contraseña y secretos débiles salvo `allow-insecure`).
- `RedisConnector.connect(String, boolean)`: acepta un secreto débil avisando en consola, para plugins cuyas versiones anteriores lo permitían (Chat).
- `ButtonBuilder.parseMaterial`, `MenuConfigUtils.parseMaterial` y `Registries` aceptan nombres con guion (`gray-stained-glass-pane`). `MenuConfig` lee `flags` además de `item-flags`, con guiones y el valor `ALL`.
- `RedisConnector` admite límites de pool propios y `resource()` para pedir una conexión y lanzar varios comandos.
- `PacketCodec.decodeUnverified` para redes que renuncian a firmar.
- `DataSources.create(..., Map)` para pasar propiedades al driver, y `CommandGroup.extraCompletions` para sugerir algo más que subcomandos en el primer argumento.
  - `PacketChannel` (pub/sub con reconexión y Redis Streams para entrega dirigida) y `NetworkSupervisor`.
- **Documentación y tests.** Javadoc en todas las clases y miembros públicos y protegidos; tests unitarios de placeholders, duraciones, `CC`, `ItemCodec`, `ConfigFile`, `CommandManager`, almacenamiento (H2) y paquetes firmados.

### Cambiado

- Los mensajes de `Command` (`sendMessage`, `sendUsage`, permiso, solo jugadores) usan el formato del `CommandManager`. Antes una plantilla MiniMessage se enviaba como texto literal.
- `CommandManager.unregister` solo retira las entradas del `CommandMap` que apuntan a sus propios comandos; un comando homónimo de otro plugin no se toca.
- `ButtonBuilder.parseMaterial` usa `Material.matchMaterial`, que también acepta `minecraft:stone`, y avisa con contexto si el material no existe.
- `Command.filterTabCompletion` compara con `Locale.ROOT`.
- `ConfigFile.getConfigurationSection` recurre a la copia del jar cuando la sección no está en el archivo.
- `FormatUtils.formatMoneyToString` es seguro entre hilos.

### Obsoleto (se eliminará en 3.0.0)

- `ItemSerialization`: sustituir por `ItemCodec`.
- `Tasks.execute*`/`executeScheduled*`: sustituir por `run`, `runAsync`, `runLater`, `runLaterAsync`, `timer` y `timerAsync`.
- `Command.setNoPermissionMessage`/`setPlayersOnlyMessage`: sustituir por `CommandManager.messages(...)` o `LanguageFile.applyTo(...)`.
- `FormatUtils.formatTimeToString`: sustituir por `DurationFormat`.

### Corregido

- `InventoryUtils.giveOrDrop(Player, ItemStack)` soltaba la pila completa en vez de solo lo que no cupo.

### Migración desde 1.x

1. Sustituir la dependencia por `com.github.7Str1kes.Nexus:nexus-core:v2.0.0` y quitar `mavenLocal()`.
2. Llamar a `LoggerUtils.sendEnable(this)` al final de un arranque correcto, y a `Nexus.shutdown(this)` en `onDisable`.
3. Sustituir `NexusAPI.get().getTasks()` y similares por las clases estáticas (`new Tasks(plugin)`, `DurationParser.parse(...)`...).
4. Recompilar.

## [1.1.13] — 2026-09-06
- `ConfigFile#getConfigurationSection` ya no devuelve una sección vacía.

## [1.1.12] — 2026-09-06
- `ButtonBuilder.parseMaterial(name, fallback, context)`.

## [1.1.11] — 2026-09-05
- `PaginatedMenu` ya no coloca el botón de "vacío" en todas las ranuras.

## [1.1.1] – [1.1.10] — 2026-09-05
- Ajustes del sistema de menús:
  - `Menu#getSize`, y `PaginatedMenu#page` protegido.
  - Protección de `openLater`/`update` ante un plugin desactivado o un jugador desconectado.
  - Atajos de `ButtonBuilder`/`Button`, y alias de `MenuManager`.
  - `Menu#open` y `Menu#shouldCancelDrag` sobrescribibles.
  - `ConfirmMenu.confirm()` y ranuras decorativas.

## [1.1.0] — 2026-09-05
- Sistema genérico de menús (`Menu`, `PaginatedMenu`, `ConfirmMenu`, `MenuManager`, `Button`).

## [1.0.6] — 2026-08-11
- Las recargas de `ConfigFile` se pueden leer con seguridad desde otros hilos.

## [1.0.4] – [1.0.5] — 2026-08-05
- Soporte de MiniMessage en `CC`, y `TextFormat` para elegir entre MiniMessage y legacy. MiniMessage acepta códigos `&`.

## [1.0.3] — 2026-08-04
- Constructores de componentes, corrección de `Tasks` y comprobación de permisos en comandos.

## [1.0.0] – [1.0.2] — 2026-06-21 / 2026-07-13
- Nexus deja de ser un plugin y pasa a ser una librería que se empaqueta en cada plugin. Utilidades de inventario, ubicaciones, configuración y comandos.
