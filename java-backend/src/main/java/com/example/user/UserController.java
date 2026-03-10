package com.example.user;

import com.example.http.HttpController;

// Vert.x Core Klassen
import io.vertx.core.Vertx;
import io.vertx.ext.web.Router;
import io.vertx.ext.web.RoutingContext;
import io.vertx.core.json.JsonObject;

// Vert.x SQL Client
import io.vertx.sqlclient.Tuple;
import io.vertx.sqlclient.Row;
import io.vertx.sqlclient.RowSet;
import io.vertx.sqlclient.Pool;

// Logger
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

// Datenbank Singleton
import com.example.database.DatabaseClient;

// Java Security (Passwort-Hashing)
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

public class UserController implements HttpController{
    
    // Logger für Debugging & Fehleranalyse
    private static final Logger logger = LoggerFactory.getLogger(UserController.class);

    // Vert.x Instanz (Event Loop)
    private final Vertx vertx;

    // Datenbank Connection Pool
    private final Pool db;

    // Konstruktor – erhält Vertx und holt DB-Instanz
    public UserController(Vertx vertx) {
        this.vertx = vertx;
        this.db = DatabaseClient.getInstance();
    }

    /*
     * Registriert alle HTTP-Routen dieses Controllers.
     */
    @Override
    public void registerRoutes(Router router) {

        // Benutzer registrieren
        router.post("/api/register").handler(this::handleRegister);
        //Login
        router.post("/api/login").handler(this::handleLogin);
        // RFID für Benutzer setzen
        router.post("/api/user/rfid").handler(this::handleSetRfid);
        // RFID von Benutzer entfernen
        router.delete("/api/user/rfid").handler(this::handleRemoveRfid);

    }

    

   private void handleRegister(RoutingContext ctx) {

        JsonObject body = ctx.body().asJsonObject();

        String username = body.getString("username");
        String password = body.getString("password");
        String rfidUid = body.getString("rfid_uid", null);
        String displayName = body.getString("display_name", null);

        // Pflichtfelder prüfen
        if (username == null || password == null || username.isBlank() || password.isBlank()) {
            ctx.response().setStatusCode(400).end("Username and password required");
            return;
        }

        // Passwort hashen
        String passwordHash = hashPassword(password);

        // Prüfen, ob Benutzername oder RFID bereits existiert
        db.preparedQuery(
                "SELECT id FROM users WHERE username = ? OR (rfid_uid IS NOT NULL AND rfid_uid = ?)")
            .execute(Tuple.of(username, rfidUid), ar -> {

                if (ar.failed()) {
                    ctx.response().setStatusCode(500).end("DB error");
                    return;
                }

                RowSet<Row> rows = ar.result();

                // Wenn Treffer existieren → Konflikt
                if (rows.size() > 0) {
                    ctx.response().setStatusCode(409).end("Username or RFID already exists");
                    return;
                }

                // Neuen Benutzer einfügen
                db.preparedQuery(
                        "INSERT INTO users (username, password_hash, display_name, rfid_uid) VALUES (?, ?, ?, ?)")
                    .execute(Tuple.of(username, passwordHash, displayName, rfidUid), insertAr -> {

                        if (insertAr.failed()) {
                            ctx.response().setStatusCode(500).end("Insert failed");
                        } else {
                            ctx.response().setStatusCode(201).end("User registered");
                        }
                    });
            });
    }

    private String hashPassword(String password) {

        try {
            // SHA-256 Algorithmus laden
            MessageDigest digest = MessageDigest.getInstance("SHA-256");

            // Passwort in Byte-Array umwandeln und hashen
            byte[] hash = digest.digest(password.getBytes(StandardCharsets.UTF_8));

            // Byte-Array in Hex-String konvertieren
            StringBuilder hexString = new StringBuilder();

            for (byte b : hash) {
                String hex = Integer.toHexString(0xff & b);

                // Führende 0 ergänzen falls nötig
                if (hex.length() == 1) hexString.append('0');

                hexString.append(hex);
            }

            return hexString.toString();

        } catch (NoSuchAlgorithmException e) {

            // Sollte bei SHA-256 nie passieren
            throw new RuntimeException(e);
        }
    }


    private void handleLogin(RoutingContext ctx) {
        JsonObject body = ctx.body().asJsonObject();

        String username = body.getString("username");
        String password = body.getString("password");

        // Validierung
        if (username == null || password == null || username.isBlank() || password.isBlank()) {
            ctx.response().setStatusCode(400).end("Username and password required");
            return;
        }

        String passwordHash = hashPassword(password); // Passwort hashen

        // Benutzer mit gegebenem Benutzernamen und Passwort-Hash suchen
        db.preparedQuery("SELECT id FROM users WHERE username = ? AND password_hash = ?")
            .execute(Tuple.of(username, passwordHash), ar -> {

                // Fehler bei DB-Abfrage
                if (ar.failed()) {
                    ctx.response().setStatusCode(500).end("DB error");
                    return;
                }

                // Wenn kein Treffer in db → ungültige Anmeldedaten
                // else → erfolgreiche Anmeldung
                if (ar.result().size() == 0) {
                    ctx.response().setStatusCode(401).end("Invalid credentials");
                } else {
                    ctx.response().setStatusCode(200).end("Login successful");
                }
            });
    }

    private void handleSetRfid(RoutingContext ctx) {

        // Request-Body als JSON lesen
        JsonObject body = ctx.body().asJsonObject();

        // Werte aus JSON extrahieren
        String username = body.getString("username");
        String rfidUid = body.getString("rfid_uid");

        // Validierung: beide Felder müssen vorhanden sein
        if (username == null || rfidUid == null || username.isBlank() || rfidUid.isBlank()) {
            ctx.response().setStatusCode(400).end("Username and RFID required");
            return;
        }

        // Prüfen, ob RFID bereits vergeben ist
        db.preparedQuery("SELECT id FROM users WHERE rfid_uid = ?")
            .execute(Tuple.of(rfidUid), ar -> {

                if (ar.failed()) {
                    ctx.response().setStatusCode(500).end("DB error");
                    return;
                }

                // Wenn Ergebnis > 0 → RFID existiert bereits
                if (ar.result().size() > 0) {
                    ctx.response().setStatusCode(409).end("RFID already assigned");
                    return;
                }

                // RFID dem Benutzer zuweisen
                db.preparedQuery("UPDATE users SET rfid_uid = ? WHERE username = ?")
                    .execute(Tuple.of(rfidUid, username), updAr -> {

                        if (updAr.failed()) {
                            ctx.response().setStatusCode(500).end("Update failed");
                        } else {
                            ctx.response().setStatusCode(200).end("RFID set");
                        }
                    });
            });
    }

    private void handleRemoveRfid(RoutingContext ctx) {

        JsonObject body = ctx.body().asJsonObject();
        String username = body.getString("username");

        // Validierung
        if (username == null || username.isBlank()) {
            ctx.response().setStatusCode(400).end("Username required");
            return;
        }

        // RFID auf NULL setzen
        db.preparedQuery("UPDATE users SET rfid_uid = NULL WHERE username = ?")
            .execute(Tuple.of(username), updAr -> {

                if (updAr.failed()) {
                    ctx.response().setStatusCode(500).end("Update failed");
                } else {
                    ctx.response().setStatusCode(200).end("RFID removed");
                }
            });
    }


}
