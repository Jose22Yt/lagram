# Despliegue global (`wss://`) para jugar entre ciudades y países

> **Importante:** `ws://127.0.0.1:8787/ws` solo sirve en el mismo teléfono. Para que dos contactos de LaGram en **diferentes ciudades o países** se conecten automáticamente, el servidor debe estar publicado en internet bajo **`wss://`** (WebSocket sobre TLS).

---

## Opción 1 — Railway / Render / Fly.io (más rápido, HTTPS/WSS automático)

1. Sube la carpeta `fw_game/server/` (usa el [Dockerfile](./Dockerfile) incluido).
2. Configura un **volumen persistente** montado en `/data` (para conservar `progress.db` en reinicios).
3. Variables de entorno:
   - `PORT=8787` (o el que asigne la plataforma)
   - `FW_DB_PATH=/data/progress.db`
4. Comprueba salud:
   ```text
   https://TU-DOMINIO/health
   ```
   Debe devolver `{"ok":true,"service":"lagram-fw-server","protocol":3,"levels":50,...}`.
5. Tu URL final para LaGram será:
   ```text
   wss://TU-DOMINIO/ws
   ```

## Opción 2 — VPS propio con Caddy (SSL automático Let's Encrypt)

```bash
docker build -t lagram-fw-server ./fw_game/server
docker run -d --name lagram-fw --restart unless-stopped \
  -p 127.0.0.1:8787:8787 \
  -v lagram_fw_data:/data \
  lagram-fw-server
```

Ejemplo de `Caddyfile`:

```caddyfile
fw.tudominio.com {
    reverse_proxy 127.0.0.1:8787
}
```

## Conectar LaGram al servidor global

En `TMessagesProj/src/main/java/org/telegram/ui/lagram/game/LagramFwGameHelper.java`:

```java
public static final String DEFAULT_SERVER_URL = "wss://TU-DOMINIO/ws";
```

*(O cámbialo en tiempo de ejecución con `LagramFwGameHelper.setServerUrl(context, "wss://TU-DOMINIO/ws")`.)*

## Consejos de latencia entre países
- Si tus usuarios están mayormente en **Latinoamérica**, elige región **Miami / Virginia / São Paulo** (ej. `us-east`, `gru`) para lograr **40–110 ms** en casi todo el continente.
- Si juegan entre **América y Europa**, región **Virginia / Madrid / Frankfurt** equilibra ambos lados (**90–180 ms**).
- El servidor ya incluye **keepalive cada 25 s**, limpieza de sockets muertos a los **55 s**, y el cliente usa **dead-reckoning adaptativo por `rttMs`** + watchdog de pong (`12 s`) + reconexión instantánea al cambiar de Wi-Fi ↔ 4G/5G.
