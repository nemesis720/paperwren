package io.github.nemesis720.gust;
import java.io.File;
/** Runs TagWriter on a real file, for tools/tags.py. */
public class TagRun { public static void main(String[] a) throws Exception {
    try { TagWriter.write(new File(a[0]), new File(a[1]), a[2], a[3], a[4]); System.out.print("ok"); } catch (TagWriter.Unsupported e) { System.out.print("refused: " + e.getMessage()); } } }
