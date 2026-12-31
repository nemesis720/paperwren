package io.github.nemesis720.gust;
import java.util.Arrays;
/** Hands the scene's data to tools/scene.py. */
public class FieldDump {
    public static void main(String[] a) {
        Field f = new Field(1.1f);
        StringBuilder s = new StringBuilder("{\"blades\":").append(Arrays.toString(f.data)).append(",\"first\":").append(Arrays.toString(f.first)).append(",\"air\":[");
        Air air = new Air(41);
        for (int i = 0; i < 400; i++) { s.append(i == 0 ? "" : ",").append(Arrays.toString(air.v)); air.step(1 / 30f, .8f); }
        s.append("],\"themes\":[");
        for (Theme t : Theme.ALL) if (!t.still) s.append(s.charAt(s.length() - 1) == '[' ? "" : ",").append("[\"" + t.name + "\"," + Arrays.toString(t.weather) + "," + Arrays.deepToString(t.c) + "]");
        System.out.println(s.append("]}"));
    }
}
