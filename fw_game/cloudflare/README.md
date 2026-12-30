# Fire & Water — Cloudflare Workers + SQLite Durable Objects (\$0/mes)

Backend global en tiempo real (**sin tarjeta**, **\$0/mes** en plan Workers Free) con protocolo **v3** idéntico al servidor Node.js:

- **1 chat (`pair_id`) = 1 Durable Object** cerca de los jugadores en la red global de Cloudflare (300+ ciudades).
- **SQLite integrado** dentro de cada sala (`this.ctx.storage.sql`): guarda `unlockedLevel`, `lastLevel`, `roles`, `bestTimeMs`, diamantes y estado de la partida activa.
- **WebSocket Hibernation API**: no consume cuota cuando no hay tráfico y despierta en milisegundos.
- **URL automática `wss://` global** sin VPS, sin Docker y sin SSL que configurar.

---

## Despliegue en 3 comandos

1. **Crea una cuenta gratuita** en https://dash.cloudflare.com/sign-up (plan **Workers Free**, no pide tarjeta).
2. **Inicia sesión y despliega** desde esta carpeta (`fw_game/cloudflare/`):
   ```bash
   cd /data/user/0/ai.antigem/files/home/lagram/fw_game/cloudflare
   npx wrangler login
   npx wrangler deploy
   ```
3. **Copia tu URL** que te imprime Wrangler (ej. `https://lagram-fw-server.TU-SUBDOMINIO.workers.dev`):
   - Verifica salud abriendo:
     `https://lagram-fw-server.TU-SUBDOMINIO.workers.dev/health`
   - Pon en [LagramFwGameHelper.java](../../TMessagesProj/src/main/java/org/telegram/ui/lagram/game/LagramFwGameHelper.java):
     ```java
     public static final String DEFAULT_SERVER_URL = "wss://lagram-fw-server.TU-SUBDOMINIO.workers.dev/ws";
     ```
   - *(El cliente ya agrega automáticamente `?pair=fw_<min>_<max>` al abrir el WebSocket para dirigir a ambos contactos al mismo Durable Object.)*

---

## Pruebas locales sin desplegar

```bash
node test/do_parity.test.mjs
```

Ejecuta `PairRoom` real sobre un mock de **SQLite Durable Object** usando `node:sqlite` (`DatabaseSync`), validando bloqueo exclusivo de avatar, intercambio mutuo, mensajes rápidos, descarte de paquetes `seq` fuera de orden, reconexión 4G → Wi-Fi y persistencia de `lastLevel`.
