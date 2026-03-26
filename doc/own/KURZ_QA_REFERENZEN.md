# Kurze Q&A mit Code-Referenzen

## 1. Wie wird zwischen Lobby, Spiel und Auswertung gewechselt?
Antwort: Die Ansicht wird zentral über showView(viewKey) gesteuert. Dort werden die Sections ein- und ausgeblendet und die Navigation synchron gehalten.
Referenzen:
- [frontend/app.js](frontend/app.js#L161)
- [frontend/app.js](frontend/app.js#L185)

## 2. Wie funktioniert der manuelle Refresh in der Lobby?
Antwort: Ein eigener Button löst direkt einen Refresh der Spielerliste aus.
Referenzen:
- [frontend/app.js](frontend/app.js#L59)
- [frontend/app.js](frontend/app.js#L196)

## 3. Wie wird der Web-Controller geöffnet?
Antwort: Beim Klick wird eine neue Controller-ID erzeugt und ein Popup mit URL-Parametern geöffnet.
Referenzen:
- [frontend/app.js](frontend/app.js#L211)
- [frontend/app.js](frontend/app.js#L185)

## 4. Wie erkennt das Backend inaktive Controller?
Antwort: Ein periodischer Task läuft alle 10 Sekunden und markiert Controller bei fehlendem Heartbeat als offline.
Referenzen:
- [java-backend/src/main/java/com/example/MainVerticle.java](java-backend/src/main/java/com/example/MainVerticle.java#L51)

## 5. Wie kommen Antworten vom MQTT im Backend an?
Antwort: Das Backend hört auf das EventBus-Topic game.mqtt.answer und übergibt die Daten an den GameService.
Referenzen:
- [java-backend/src/main/java/com/example/MainVerticle.java](java-backend/src/main/java/com/example/MainVerticle.java#L87)

## 6. Wie werden neue Controller per MQTT registriert?
Antwort: Das EventBus-Topic controller.mqtt.register verarbeitet die Registrierung und übergibt an den PlayerService.
Referenzen:
- [java-backend/src/main/java/com/example/MainVerticle.java](java-backend/src/main/java/com/example/MainVerticle.java#L113)

## 7. Wie wird der Ready-Status aus MQTT in die Lobby geschrieben?
Antwort: Das Topic lobby.mqtt.ready wird konsumiert und der Status in der Lobby aktualisiert, inklusive Fallback über controllerId.
Referenzen:
- [java-backend/src/main/java/com/example/MainVerticle.java](java-backend/src/main/java/com/example/MainVerticle.java#L141)

## 8. Wo werden die HTTP-Routen registriert?
Antwort: Alle Controller registrieren ihre Endpunkte zentral über registerRoutes.
Referenzen:
- [java-backend/src/main/java/com/example/MainVerticle.java](java-backend/src/main/java/com/example/MainVerticle.java#L189)

## 9. Wie arbeitet der Arduino im Hauptloop?
Antwort: Der Loop pollt RFID kontinuierlich und prüft danach die Buttons.
Referenzen:
- [arduino/src/main.cpp](arduino/src/main.cpp#L67)
- [arduino/src/main.cpp](arduino/src/main.cpp#L69)
- [arduino/src/main.cpp](arduino/src/main.cpp#L72)

## 10. Was passiert beim Button-Druck am Controller?
Antwort: In handleButtons werden Tastendrücke erkannt, LED-Feedback ausgelöst und bei Gelb die MAC als MQTT-Debug publiziert.
Referenzen:
- [arduino/src/main.cpp](arduino/src/main.cpp#L13)
- [arduino/src/main.cpp](arduino/src/main.cpp#L19)

## 11. Wo wird die MQTT-Verbindung beim Start geprüft?
Antwort: In setup wird ensureConnected aufgerufen und das Ergebnis seriell geloggt.
Referenzen:
- [arduino/src/main.cpp](arduino/src/main.cpp#L45)
- [arduino/src/main.cpp](arduino/src/main.cpp#L60)

## 12. Kurze Prüfungsfrage zur Architektur
Frage: Warum kombiniert das Projekt REST und MQTT?
Kurzantwort: REST ist gut für klassische Request-Response-Flows im Web-Frontend. MQTT ist ideal für asynchrone, eventbasierte Kommunikation mit Hardware-Controllern und Heartbeats.
Referenzen:
- [java-backend/src/main/java/com/example/MainVerticle.java](java-backend/src/main/java/com/example/MainVerticle.java#L87)
- [java-backend/src/main/java/com/example/MainVerticle.java](java-backend/src/main/java/com/example/MainVerticle.java#L189)
- [frontend/app.js](frontend/app.js#L185)
