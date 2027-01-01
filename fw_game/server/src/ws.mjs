import { createHash } from "node:crypto";

const WS_MAGIC = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";
const MAX_PAYLOAD_BYTES = 128 * 1024;

/**
 * Minimal, standards-compliant RFC 6455 WebSocket wrapper over Node's raw socket.
 * Includes server-side ping/pong liveness tracking so half-open mobile/WAN
 * sockets across countries are reaped promptly.
 */
export function acceptWebSocket(req, socket, onMessage, onClose) {
  const key = req.headers["sec-websocket-key"];
  if (!key || typeof key !== "string") {
    socket.write("HTTP/1.1 400 Bad Request\r\n\r\n");
    socket.destroy();
    return null;
  }

  const accept = createHash("sha1")
    .update(key + WS_MAGIC)
    .digest("base64");

  socket.write(
    [
      "HTTP/1.1 101 Switching Protocols",
      "Upgrade: websocket",
      "Connection: Upgrade",
      `Sec-WebSocket-Accept: ${accept}`,
      "",
      "",
    ].join("\r\n")
  );
  socket.setNoDelay(true);
  socket.setKeepAlive(true, 15000);

  let buffer = Buffer.alloc(0);
  let closed = false;
  let fragChunks = [];
  let fragBytes = 0;
  let fragOpcode = 0;
  let lastSeenAt = Date.now();

  const client = {
    isOpen: () => !closed && !socket.destroyed,
    getLastSeenAt: () => lastSeenAt,
    sendJson(obj) {
      if (!client.isOpen()) return false;
      const payload = Buffer.from(JSON.stringify(obj), "utf8");
      return sendFrame(0x1, payload);
    },
    sendPing() {
      if (!client.isOpen()) return false;
      return sendFrame(0x9, Buffer.alloc(0));
    },
    terminate() {
      if (closed) return;
      closed = true;
      try {
        socket.destroy();
      } catch {
        // ignore
      }
      onClose?.();
    },
    close(code = 1000, reason = "") {
      if (closed) return;
      closed = true;
      if (!socket.destroyed) {
        const r = Buffer.from(reason, "utf8");
        const buf = Buffer.alloc(2 + r.length);
        buf.writeUInt16BE(code, 0);
        r.copy(buf, 2);
        try {
          sendFrame(0x8, buf);
        } catch {
          // ignore
        }
        socket.end();
      }
      onClose?.();
    },
  };

  function sendFrame(opcode, payload) {
    if (socket.destroyed) return false;
    const len = payload.length;
    let header;
    if (len < 126) {
      header = Buffer.alloc(2);
      header[0] = 0x80 | opcode;
      header[1] = len;
    } else if (len < 65536) {
      header = Buffer.alloc(4);
      header[0] = 0x80 | opcode;
      header[1] = 126;
      header.writeUInt16BE(len, 2);
    } else {
      header = Buffer.alloc(10);
      header[0] = 0x80 | opcode;
      header[1] = 127;
      header.writeBigUInt64BE(BigInt(len), 2);
    }
    try {
      socket.write(Buffer.concat([header, payload]));
      return true;
    } catch {
      client.terminate();
      return false;
    }
  }

  function processBuffer() {
    while (buffer.length >= 2) {
      const b0 = buffer[0];
      const b1 = buffer[1];
      const fin = (b0 & 0x80) !== 0;
      const opcode = b0 & 0x0f;
      const masked = (b1 & 0x80) !== 0;
      let payloadLen = b1 & 0x7f;
      let offset = 2;

      if (payloadLen === 126) {
        if (buffer.length < 4) return;
        payloadLen = buffer.readUInt16BE(2);
        offset = 4;
      } else if (payloadLen === 127) {
        if (buffer.length < 10) return;
        const bigLen = buffer.readBigUInt64BE(2);
        if (bigLen > BigInt(MAX_PAYLOAD_BYTES)) {
          client.close(1009, "Message too big");
          return;
        }
        payloadLen = Number(bigLen);
        offset = 10;
      }

      if (payloadLen > MAX_PAYLOAD_BYTES) {
        client.close(1009, "Message too big");
        return;
      }

      const maskLen = masked ? 4 : 0;
      if (buffer.length < offset + maskLen + payloadLen) return;

      let payload = buffer.subarray(offset + maskLen, offset + maskLen + payloadLen);
      if (masked) {
        const mask = buffer.subarray(offset, offset + 4);
        const unmasked = Buffer.allocUnsafe(payloadLen);
        for (let i = 0; i < payloadLen; i++) {
          unmasked[i] = payload[i] ^ mask[i & 3];
        }
        payload = unmasked;
      }
      buffer = buffer.subarray(offset + maskLen + payloadLen);
      lastSeenAt = Date.now();

      if (opcode === 0x8) {
        client.close(1000);
        return;
      }
      if (opcode === 0x9) {
        sendFrame(0xa, payload);
        continue;
      }
      if (opcode === 0xa) {
        continue;
      }

      if (opcode === 0x0) {
        fragBytes += payload.length;
        if (fragBytes > MAX_PAYLOAD_BYTES) {
          fragChunks = [];
          fragBytes = 0;
          fragOpcode = 0;
          client.close(1009, "Message too big");
          return;
        }
        fragChunks.push(payload);
        if (fin && fragOpcode === 0x1) {
          const full = Buffer.concat(fragChunks);
          fragChunks = [];
          fragBytes = 0;
          fragOpcode = 0;
          handleText(full.toString("utf8"));
        }
      } else if (opcode === 0x1) {
        if (fin) {
          handleText(payload.toString("utf8"));
        } else {
          fragOpcode = opcode;
          fragChunks = [payload];
          fragBytes = payload.length;
        }
      }
    }
  }

  function handleText(text) {
    let msg;
    try {
      msg = JSON.parse(text);
    } catch {
      client.sendJson({ type: "error", code: "bad_json", message: "JSON inválido" });
      return;
    }
    if (msg && typeof msg === "object") {
      onMessage(msg);
    }
  }

  socket.on("data", (chunk) => {
    if (closed) return;
    buffer = buffer.length === 0 ? chunk : Buffer.concat([buffer, chunk]);
    processBuffer();
  });

  socket.on("end", () => client.close(1000));
  socket.on("error", () => client.terminate());
  socket.on("close", () => {
    if (!closed) {
      closed = true;
      onClose?.();
    }
  });

  return client;
}
