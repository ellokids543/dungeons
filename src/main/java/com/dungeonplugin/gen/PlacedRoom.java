package com.dungeonplugin.gen;

import java.util.Arrays;

/** A room template placed on the cell grid with a rotation. */
public final class PlacedRoom {
    public final int index;
    public final RoomTemplate template;
    public final int rotation;
    public final int ox, oz; // min-corner cell
    public final RoomTemplate.Shape shape;
    public final int[] linkRoom, linkDoor;
    public boolean mainPath;

    PlacedRoom(int index, RoomTemplate t, int rotation, int ox, int oz) {
        this.index = index; this.template = t; this.rotation = rotation & 3; this.ox = ox; this.oz = oz;
        this.shape = t.shape(rotation);
        int n = shape.doors().size();
        linkRoom = new int[n]; linkDoor = new int[n];
        Arrays.fill(linkRoom, -1); Arrays.fill(linkDoor, -1);
    }

    public int w() { return shape.w(); }
    public int h() { return shape.h(); }
    public RoomType type() { return template.type; }
    public boolean contains(int cx, int cz) { return cx >= ox && cz >= oz && cx < ox + w() && cz < oz + h(); }
    public int doorCellX(int d) { return ox + shape.doors().get(d).cx(); }
    public int doorCellZ(int d) { return oz + shape.doors().get(d).cz(); }
    public Side doorSide(int d) { return shape.doors().get(d).side(); }
    public boolean doorFree(int d) { return linkRoom[d] < 0; }
    public int doorCount() { return linkRoom.length; }
}
