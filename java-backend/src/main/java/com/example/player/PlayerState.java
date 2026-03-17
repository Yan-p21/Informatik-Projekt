package com.example.player;

/**
 * Simple data holder for a player in the lobby.
 */
public class PlayerState {
    private final String username;
    private String controllerId;
    enum Status {
        NOT_READY,
        READY,
    }
    enum ConnectionStatus {
        CONNECTED,
        DISCONNECTED,
    }
    private Status status;
    private ConnectionStatus connectionStatus;

    public PlayerState(String username, String controllerId) {
        this.username = username;
        this.controllerId = controllerId;
        this.status = Status.NOT_READY;
        this.connectionStatus = ConnectionStatus.DISCONNECTED;
    }

    public String getUsername() {
        return username;
    }

    public String getControllerId() {
        return controllerId;
    }

    public void setControllerId(String controllerId) {
        this.controllerId = controllerId;
    }


    public Status getStatus() {
        return status;
    }

    public boolean isReady() {
        return status == Status.READY;
    }

    public void setReady(boolean ready) {
        this.status = ready ? Status.READY : Status.NOT_READY;
    }

    public boolean isConnected() {
        return connectionStatus == ConnectionStatus.CONNECTED;
    }

    public void setConnected(boolean connected) {
        this.connectionStatus = connected ? ConnectionStatus.CONNECTED : ConnectionStatus.DISCONNECTED;
    }
}