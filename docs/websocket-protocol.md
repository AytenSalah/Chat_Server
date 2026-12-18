# WebSocket protocol

Endpoint: `ws://<host>:8081/ws` in the local development profile (use `wss://` behind TLS in production). A connection must have a user identity established during the WebSocket handshake. The server binds that identity to the session; clients must not choose the sender identity in a message.

All frames are UTF-8 JSON text. Every frame has this envelope:

```json
{
  "requestId": "client-generated-correlation-id",
  "type": "SEND_MESSAGE",
  "payload": {}
}
```

`requestId` is optional. When supplied, it must be a non-empty string of at most 128 characters and is echoed in the response. `type` and object-valued `payload` are required. Unknown payload fields are ignored for forward compatibility. The server returns one operation response for each valid request; asynchronous room events use `NEW_MESSAGE` and do not include a `requestId`.

## Client-to-server messages

| Type | Required payload | Optional payload | Behavior |
|---|---|---|---|
| `JOIN_ROOM` | `roomId` positive integer | `password` string; `userId` positive integer equal to the handshake identity | Verifies the room password, joins the user, and subscribes this connection to room events. |
| `UNSUBSCRIBE_ROOM` | `roomId` positive integer | `userId` positive integer equal to the handshake identity | Verifies membership and unsubscribes only this WebSocket connection. Persistent membership is retained. |
| `SEND_MESSAGE` | `roomId` positive integer, `clientMessageId` UUID, non-blank `content` string | `senderId` positive integer equal to the handshake identity | Persists a message from the handshake identity. `content` is limited to 4,000 characters by default. |
| `FETCH_HISTORY` | `roomId` positive integer | `afterSequence` non-negative integer (default `0`), `limit` integer from `1` through `100` (default `50`), `userId` positive integer equal to the handshake identity | Returns member-visible messages whose sequence is greater than `afterSequence`. The connection is subscribed to that room. |
| `RESUME` | `roomId` positive integer | `lastSeenSequence` non-negative integer (default `0`), `limit` integer from `1` through `100` (default `50`), `userId` positive integer equal to the handshake identity | Returns member-visible messages after the client's last persisted sequence. The connection is subscribed to that room. |

Integers must be JSON integers (not strings, fractions, or booleans). Supplied `userId` and `senderId` values are compatibility checks only; identity always comes from the handshake. Room membership is required for sending, fetching history, resuming, and unsubscribing. `SEND_MESSAGE` does not subscribe a connection; use `JOIN_ROOM`, `FETCH_HISTORY`, or `RESUME` to subscribe.

## Server-to-client messages

| Type | Payload | Meaning |
|---|---|---|
| `JOIN_SUCCESS` | `roomId`, `userId`, `latestSequence` | Room membership succeeded; `latestSequence` is the current high-water mark at join time. |
| `UNSUBSCRIBE_SUCCESS` | `roomId` | This connection is no longer subscribed; the user's persistent membership remains. |
| `MESSAGE_ACK` | `messageId`, `roomId`, `senderId`, `clientMessageId`, `sequenceNumber`, `content`, `createdAt`, `duplicate` | The message is durably accepted, or an idempotent retry resolves to the already stored message. |
| `NEW_MESSAGE` | `messageId`, `roomId`, `senderId`, `clientMessageId`, `sequenceNumber`, `content`, `createdAt` | A newly stored room message, broadcast to subscribed connections. Retries do not create a second broadcast. |
| `HISTORY_RESPONSE` | `roomId`, `afterSequence`, `limit`, `hasMore`, `messages` | Ordered page of messages after the requested sequence. Each message contains the `NEW_MESSAGE` fields. |
| `ERROR` | `code`, `message` | Operation failed. When a valid `requestId` was provided, it is echoed. |

All timestamps are ISO-8601 UTC instants. `messageId` is the server-assigned persistent message identifier. `clientMessageId` is a client-generated UUID and must be reused for retries of the same logical send. `sequenceNumber` is a server-assigned, monotonically increasing number within a room; it defines message order and the recovery cursor. `roomId` and `senderId` refer to persisted room and user identifiers.

## Examples

Join a room:

```json
{"requestId":"j1","type":"JOIN_ROOM","payload":{"roomId":9,"password":"room-password"}}
```

Successful join:

```json
{"requestId":"j1","type":"JOIN_SUCCESS","payload":{"roomId":9,"userId":42,"latestSequence":17}}
```

Send a message:

```json
{"requestId":"m1","type":"SEND_MESSAGE","payload":{"roomId":9,"clientMessageId":"c173e19f-ae31-4c18-b928-a3914e76e034","content":"Hello"}}
```

Acknowledgment and room event:

```json
{"requestId":"m1","type":"MESSAGE_ACK","payload":{"messageId":81,"roomId":9,"senderId":42,"clientMessageId":"c173e19f-ae31-4c18-b928-a3914e76e034","sequenceNumber":18,"content":"Hello","createdAt":"2026-12-18T05:21:41Z","duplicate":false}}
{"type":"NEW_MESSAGE","payload":{"messageId":81,"roomId":9,"senderId":42,"clientMessageId":"c173e19f-ae31-4c18-b928-a3914e76e034","sequenceNumber":18,"content":"Hello","createdAt":"2026-12-18T05:21:41Z"}}
```

Resume after the last message the client has applied:

```json
{"requestId":"r1","type":"RESUME","payload":{"roomId":9,"lastSeenSequence":16,"limit":50}}
```

```json
{"requestId":"r1","type":"HISTORY_RESPONSE","payload":{"roomId":9,"afterSequence":16,"limit":50,"hasMore":false,"messages":[{"messageId":81,"roomId":9,"senderId":42,"clientMessageId":"c173e19f-ae31-4c18-b928-a3914e76e034","sequenceNumber":18,"content":"Hello","createdAt":"2026-12-18T05:21:41Z"}]}}
```

Validation failure:

```json
{"requestId":"m1","type":"ERROR","payload":{"code":"VALIDATION_ERROR","message":"roomId must be positive"}}
```

Unsubscribe this connection from a room:

```json
{"requestId":"u1","type":"UNSUBSCRIBE_ROOM","payload":{"roomId":9}}
{"requestId":"u1","type":"UNSUBSCRIBE_SUCCESS","payload":{"roomId":9}}
```

## Acknowledgment, ordering, and recovery

The server sends `MESSAGE_ACK` only after persistence. Retrying a send with the same `(roomId, senderId, clientMessageId)` returns the original message and sequence with `duplicate: true`; it does not allocate another sequence or broadcast a second `NEW_MESSAGE`. Clients should deduplicate by `messageId` (or the room sequence) and apply messages in ascending `sequenceNumber`.

Room broadcasts are best-effort while a connection is active. After reconnecting, send `RESUME` with the last sequence successfully applied, then apply the returned messages in sequence order. If `hasMore` is true, request the next page using the last returned sequence as the cursor. A client should advance its cursor only after applying a message; this makes retries safe after interrupted delivery.

## Errors

| Code | Meaning |
|---|---|
| `INVALID_JSON` | Frame is malformed or is not a JSON object. |
| `UNKNOWN_TYPE` | `type` is not a supported client operation. |
| `VALIDATION_ERROR` | Envelope or operation payload is invalid, or supplied identity does not match the handshake identity. |
| `BAD_REQUEST` | Operation cannot be completed, such as a wrong room password or missing membership. |
| `NOT_FOUND` | Referenced room does not exist. |
| `INTERNAL_ERROR` | Unexpected server failure. |

Errors contain a safe human-readable `message`; clients should branch on `code`, not message text.
