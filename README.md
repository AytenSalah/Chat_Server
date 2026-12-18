# Chat_Server

Real-time chat backend with private rooms, ordered message storage, and recovery after disconnections.

## Run locally

Requirements: Java 17+, Maven, and SQL Server running on `localhost:14330`. The SQL Server login `chat_server` must be enabled and configured in `src/main/resources/application-dev.properties`.

Create the local database and grant the development login the permissions needed by Flyway:

```powershell
sqlcmd -S tcp:localhost,14330 -E -d master -i setup-local-db.sql
```

Then start the application:

```powershell
mvn clean spring-boot:run
```

The development profile listens on port `8081`; the WebSocket endpoint is `/ws`.

## WebSocket protocol

The message envelope, operation payloads, validation rules, error codes, and recovery behavior are specified in [docs/websocket-protocol.md](docs/websocket-protocol.md).
