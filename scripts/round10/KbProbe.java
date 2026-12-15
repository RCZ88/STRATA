import bf.game.Keybinds;
import java.lang.reflect.Field;
public class KbProbe {
   public static void main(String[] a) throws Exception {
      Field f = Keybinds.class.getDeclaredField("BINDS");
      f.setAccessible(true);
      java.util.Map<String, Integer> m = (java.util.Map<String, Integer>) f.get(null);
      System.out.println("CULL=" + m.get("CULL") + " VIEW=" + m.get("VIEW") + " scheme=" + m.get("scheme"));
      System.out.println("is(VIEW,294)=" + Keybinds.is(Keybinds.InputAction.VIEW, 294) + " is(CULL,294)=" + Keybinds.is(Keybinds.InputAction.CULL, 294) + " is(CULL,301)=" + Keybinds.is(Keybinds.InputAction.CULL, 301));
   }
}
