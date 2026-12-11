package com.dungeonplugin.gen;
import java.util.*;
public final class TestRooms {
  public static List<RoomTemplate> all(){ List<RoomTemplate> l=new ArrayList<>();
    l.add(new RoomTemplate("start_hall",RoomType.START,1,1,9,3,0,List.of(new Door(0,0,Side.N), new Door(0,0,Side.S), new Door(0,0,Side.W), new Door(0,0,Side.E)),List.of("all"),List.of(),null));
    l.add(new RoomTemplate("start_long",RoomType.START,2,1,9,2,0,List.of(new Door(0,0,Side.N), new Door(0,0,Side.S), new Door(1,0,Side.N), new Door(1,0,Side.S), new Door(0,0,Side.W), new Door(1,0,Side.E)),List.of("all"),List.of(),null));
    l.add(new RoomTemplate("corridor_straight",RoomType.CORRIDOR,1,1,7,5,0,List.of(new Door(0,0,Side.N), new Door(0,0,Side.S)),List.of("all"),List.of(),null));
    l.add(new RoomTemplate("corridor_corner",RoomType.CORRIDOR,1,1,7,3,0,List.of(new Door(0,0,Side.N), new Door(0,0,Side.E)),List.of("all"),List.of(),null));
    l.add(new RoomTemplate("corridor_t",RoomType.CORRIDOR,1,1,7,2,0,List.of(new Door(0,0,Side.N), new Door(0,0,Side.E), new Door(0,0,Side.W)),List.of("all"),List.of(),null));
    l.add(new RoomTemplate("corridor_long",RoomType.CORRIDOR,1,2,7,3,0,List.of(new Door(0,0,Side.N), new Door(0,1,Side.S)),List.of("all"),List.of(),null));
    l.add(new RoomTemplate("combat_small",RoomType.COMBAT,1,1,9,3,0,List.of(new Door(0,0,Side.N), new Door(0,0,Side.S), new Door(0,0,Side.W), new Door(0,0,Side.E)),List.of("all"),List.of(),null));
    l.add(new RoomTemplate("combat_square",RoomType.COMBAT,2,2,10,5,0,List.of(new Door(0,0,Side.N), new Door(0,1,Side.S), new Door(1,0,Side.N), new Door(1,1,Side.S), new Door(0,0,Side.W), new Door(1,0,Side.E), new Door(0,1,Side.W), new Door(1,1,Side.E)),List.of("all"),List.of(),null));
    l.add(new RoomTemplate("combat_hall",RoomType.COMBAT,3,1,9,3,0,List.of(new Door(0,0,Side.N), new Door(0,0,Side.S), new Door(1,0,Side.N), new Door(1,0,Side.S), new Door(2,0,Side.N), new Door(2,0,Side.S), new Door(0,0,Side.W), new Door(2,0,Side.E)),List.of("all"),List.of(),null));
    l.add(new RoomTemplate("combat_cross",RoomType.COMBAT,2,2,10,3,0,List.of(new Door(1,0,Side.N), new Door(1,1,Side.S), new Door(0,1,Side.W), new Door(1,1,Side.E)),List.of("all"),List.of(),null));
    l.add(new RoomTemplate("elite_arena",RoomType.ELITE,2,2,11,4,0,List.of(new Door(0,0,Side.N), new Door(0,1,Side.S), new Door(1,0,Side.N), new Door(1,1,Side.S), new Door(0,0,Side.W), new Door(1,0,Side.E), new Door(0,1,Side.W), new Door(1,1,Side.E)),List.of("all"),List.of(),null));
    l.add(new RoomTemplate("elite_crossing",RoomType.ELITE,3,3,11,2,0,List.of(new Door(1,0,Side.N), new Door(1,2,Side.S), new Door(0,1,Side.W), new Door(2,1,Side.E)),List.of("all"),List.of(),null));
    l.add(new RoomTemplate("miniboss_hall",RoomType.MINIBOSS,3,3,12,3,0,List.of(new Door(1,0,Side.N), new Door(1,2,Side.S), new Door(0,1,Side.W), new Door(2,1,Side.E), new Door(0,0,Side.N), new Door(2,2,Side.S)),List.of("all"),List.of(),null));
    l.add(new RoomTemplate("miniboss_pit",RoomType.MINIBOSS,2,2,12,2,0,List.of(new Door(0,0,Side.N), new Door(0,1,Side.S), new Door(1,0,Side.N), new Door(1,1,Side.S), new Door(0,0,Side.W), new Door(1,0,Side.E), new Door(0,1,Side.W), new Door(1,1,Side.E)),List.of("all"),List.of(),null));
    l.add(new RoomTemplate("treasure_vault",RoomType.TREASURE,1,1,8,3,2,List.of(new Door(0,0,Side.N), new Door(0,0,Side.S), new Door(0,0,Side.E), new Door(0,0,Side.W)),List.of("all"),List.of(),null));
    l.add(new RoomTemplate("treasure_gallery",RoomType.TREASURE,2,1,8,2,3,List.of(new Door(0,0,Side.N), new Door(0,0,Side.S), new Door(1,0,Side.N), new Door(1,0,Side.S), new Door(0,0,Side.W), new Door(1,0,Side.E)),List.of("all"),List.of(),null));
    l.add(new RoomTemplate("puzzle_chamber",RoomType.PUZZLE,2,2,9,3,0,List.of(new Door(0,0,Side.N), new Door(0,1,Side.S), new Door(1,0,Side.N), new Door(1,1,Side.S), new Door(0,0,Side.W), new Door(1,0,Side.E), new Door(0,1,Side.W), new Door(1,1,Side.E)),List.of("all"),List.of(),null));
    l.add(new RoomTemplate("puzzle_cell",RoomType.PUZZLE,1,1,9,2,0,List.of(new Door(0,0,Side.N), new Door(0,0,Side.S), new Door(0,0,Side.W), new Door(0,0,Side.E)),List.of("all"),List.of(),null));
    l.add(new RoomTemplate("boss_arena",RoomType.BOSS,3,3,16,3,0,List.of(new Door(1,0,Side.N), new Door(1,2,Side.S), new Door(0,1,Side.W), new Door(2,1,Side.E)),List.of("all"),List.of(),null));
    l.add(new RoomTemplate("boss_pit",RoomType.BOSS,4,4,16,2,0,List.of(new Door(1,3,Side.S), new Door(2,3,Side.S), new Door(0,1,Side.W), new Door(3,2,Side.E), new Door(2,0,Side.N)),List.of("all"),List.of(),null));
    return l; } }
