package ru.nexora.menus;

import cn.nukkit.level.Level;

import java.util.HashMap;
import java.util.Map;

/**
 * What the server remembers about the menu of one player: where the two fake chests stand, which
 * window is open, and a counter that cancels delayed tasks that became outdated.
 */
final class Session {
    /** Position of the first (lead) chest; the second one is at x + 1. */
    int x;
    int y;
    int z;
    Level level;
    /** True while the two fake chests are shown to the client. */
    boolean placed;
    /** The window the player has open now, or null. */
    ChestMenu current;
    /** True while a window is closed only because another one is about to open. */
    boolean navigating;
    /** Grows with every open/close; a delayed task runs only if the value did not change. */
    int token;
    long lastClick;
    /**
     * Window ids the server has just closed itself (window id -> time until which we wait for the client's
     * confirmation). The client answers a server-initiated close with a close packet of its own; the window
     * is already gone by then, and Nukkit-MOT would answer such a packet with a "response" close that the
     * client never asked for (the PacketViolationWarning in the console). That confirmation is swallowed.
     */
    final Map<Integer, Long> serverClosed = new HashMap<>();
}
