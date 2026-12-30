# Fire & Water — Integración nativa 1 a 1 para LaGram

Juego cooperativo minimalista para **chats privados 1 a 1** de LaGram:

- **1 chat = 1 sala = 1 progreso compartido** (`pair_id = fw_<minId>_<maxId>`).
- **Sin menús innecesarios**: sin login, sin modo solo, sin amigos, sin lobbies, sin anuncios ni Play Billing.
- **50 niveles reales** convertidos desde `F & W_ Online_2.5.7.apks` (`assets/Level1.xml`…`Level50.xml`).
- **Peso total integrado en LaGram**: **~550 KB** (en `TMessagesProj/src/main/assets/fw_game/`), frente a ~58.6 MB del `.apks` original.
- **Cero dependencias npm externas**: el servidor usa solo módulos nativos de Node.js (`node:http`, `node:crypto` RFC 6455, `node:sqlite`).

---

## Estructura

```text
fw_game/
├── shared/protocol.json          # Contrato único LaGram <-> cliente <-> servidor
├── tools/
│   ├── convert_levels.py         # Convierte los 50 XML del .apks a JSON compacto
│   └── sync_to_lagram.py         # Copia el cliente listo a assets/fw_game/
├── client/                       # Motor 2D HTML5 Canvas + Web Audio + multi-touch
│   ├── index.html
│   ├── styles.css
│   ├── data/levels.json          # 50 niveles verificados (477.8 KB)
│   └── src/
│       ├── bridge.js             # Puente window.LagramFwBridge (+ fallback navegador)
│       ├── net.js                # Cliente WebSocket con reconexión automática
│       ├── physics.js            # Físicas 60 Hz (rampas, puertas, palancas, placas, cajas, bolas, fluidos)
│       ├── renderer.js           # Render Canvas 2D con caché offscreen y partículas
│       ├── audio.js              # Efectos Web Audio procedurales
│       ├── controls.js           # Controles táctiles multi-touch + teclado
│       └── main.js               # Bucle principal, HUD y sincronización
└── server/                       # Servidor WebSocket + SQLite sin dependencias
    ├── src/
    │   ├── server.mjs            # HTTP (/health, /api/progress/:pairId) + WS (/ws)
    │   ├── ws.mjs                # Implementación RFC 6455 nativa
    │   ├── rooms.mjs             # Salas automáticas por pair_id, roles, sync de nivel
    │   ├── db.mjs                # Persistencia SQLite (node:sqlite DatabaseSync)
    │   └── levels_meta.json      # Metadatos de diamantes y mecanismos por nivel
    └── test/smoke.test.mjs       # Prueba end-to-end de 2 jugadores + persistencia DB
```

### Archivos en el código Android de LaGram

- `TMessagesProj/src/main/java/org/telegram/ui/lagram/game/LagramFwGameHelper.java` — `pair_id`, validaciones de chat privado, URL del servidor (`SharedPreferences("lagram_fw_game")`), texto de invitación y caché local.
- `TMessagesProj/src/main/java/org/telegram/ui/lagram/game/LagramFwGameBridge.java` — `@JavascriptInterface` (`window.LagramFwBridge`).
- `TMessagesProj/src/main/java/org/telegram/ui/lagram/game/LagramFwGameFragment.java` — `BaseFragment` pantalla completa que sirve `assets/fw_game/` sobre el origen HTTPS virtual `https://fwgame.lagram.local/` (sin errores CORS de `file://`).
- `TMessagesProj/src/main/java/org/telegram/ui/ChatActivity.java` — hook mínimo en el menú de chats privados 1 a 1 (`lagram_fw_game = 77`).
- `TMessagesProj/src/main/assets/fw_game/` — copia lista del cliente.

---

## Cómo ejecutar el servidor

Requiere Node.js `>= 22.5` (probado en `v26.13.1`):

```bash
cd fw_game/server
node src/server.mjs
```

- Salud: `GET http://localhost:8787/health`
- Progreso de un chat: `GET http://localhost:8787/api/progress/fw_1001_2002`
- WebSocket: `ws://localhost:8787/ws`
- Base de datos SQLite: `fw_game/server/data/progress.db` (configurable con `FW_DB_PATH`).

Para correr las pruebas automáticas:

```bash
node fw_game/server/test/smoke.test.mjs
```

---

## Cómo probar 2 jugadores en navegador

Sirve `fw_game/client/` con cualquier servidor estático (`python3 -m http.server 4173 --directory fw_game/client`) y abre 2 pestañas:

- Jugador 1 (Fuego): `http://localhost:4173/?me=1001&peer=2002&meName=Luis&peerName=Ana&ws=ws://127.0.0.1:8787/ws`
- Jugador 2 (Agua): `http://localhost:4173/?me=2002&peer=1001&meName=Ana&peerName=Luis&ws=ws://127.0.0.1:8787/ws`

Controles de teclado: `A`/`D` o `←`/`→` para moverse, `W`/`↑`/`Espacio` para saltar.

---

## Configurar la URL real del servidor en producción

En `LagramFwGameHelper.java`, cambia `DEFAULT_SERVER_URL` de `"ws://127.0.0.1:8787/ws"` a tu servidor HTTPS/WSS desplegado (por ejemplo `"wss://fw.tudominio.com/ws"`), o llámalo en tiempo de ejecución con `LagramFwGameHelper.setServerUrl(context, url)`.

## Actualizar cliente o niveles

```bash
# Reconvertir niveles desde un .apks actualizado:
python3 fw_game/tools/convert_levels.py /ruta/al/archivo.apks

# Sincronizar cambios de fw_game/client/ hacia LaGram:
python3 fw_game/tools/sync_to_lagram.py
```

## Próximos pasos recomendados antes de producción

1. Firmar la identidad (`userId` + `pairId`) en el backend con un token/HMAC si el juego crece públicamente.
2. Agregar un detector de toque sobre mensajes `#lagram_fw_N` en `ChatActivity` para abrir el nivel invitado en 1 toque.
3. Reemplazar los gráficos procedurales por tus spritesheets originales de Unity si deseas el arte exacto del APK.
