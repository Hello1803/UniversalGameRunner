package com.gamerunner.lan;

import java.io.Closeable;

/** Shared game-facing contract; transport and invitations remain native. */
public interface RoomSession extends Closeable {
    String getInvitation();
    boolean isHost();
    int getPlayers();
    boolean isClosed();
    void send(String payload);
    @Override void close();
}
