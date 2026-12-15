package bf.ui;

/**
 * v5.7 (spec 6.2): UE5 "Slate Render/Game Command Queue" pattern - a
 * pre-allocated PRIMITIVE ring buffer of UI commands drained at the start of
 * each 20 TPS tick. Command = (opcode, entityId, slotA, slotB, intParam,
 * floatParam) stored in six parallel int arrays (float bits stored raw via
 * Float.floatToRawIntBits).
 *
 * Zero heap allocation on both the producer and the consumer path. Overflow
 * policy: the oldest command is dropped and an overflow counter increments -
 * the UI must never stall the simulation.
 */
public final class UICommandRingBuffer {
   public static final int OP_SET_SLOT = 1;
   public static final int OP_QUICK_STACK = 2;
   public static final int OP_OPEN_MACHINE = 3;
   public static final int OP_CONFIGURE_PORT = 4;
   public static final int OP_SELECT_RECIPE = 5;
   public static final int OP_SET_OVERCLOCK = 6;
   public static final int OP_TOGGLE_POWER = 7;
   public static final int OP_RENAME_MACHINE = 8;
   public static final int OP_SLOT_CLICK = 9;
   public static final int OP_SLOT_CLICK_ALL = 10;
   public static final int OP_CYCLE_TAB = 11;
   public static final int OP_SLIDER_DRAG = 12;
   public static final int OP_DROP_STACK = 13;
   public static final int OP_CONTEXT_CRAFT = 14;
   public static final int CAPACITY = 1024;

   private final int[] opcode = new int[CAPACITY];
   private final int[] entityId = new int[CAPACITY];
   private final int[] slotA = new int[CAPACITY];
   private final int[] slotB = new int[CAPACITY];
   private final int[] intParam = new int[CAPACITY];
   private final int[] floatBits = new int[CAPACITY];
   private int head;
   private int tail;
   private int dropped;

   /** producer: enqueue a command. Returns false iff the ring overflowed (oldest dropped). */
   public boolean offer(int var1, int var2, int var3, int var4, int var5, float var6) {
      int var7 = (this.tail + 1) % CAPACITY;
      if (var7 == this.head) {
         // drop the OLDEST command - the UI never blocks the sim
         this.head = (this.head + 1) % CAPACITY;
         this.dropped++;
      }

      this.opcode[this.tail] = var1;
      this.entityId[this.tail] = var2;
      this.slotA[this.tail] = var3;
      this.slotB[this.tail] = var4;
      this.intParam[this.tail] = var5;
      this.floatBits[this.tail] = Float.floatToRawIntBits(var6);
      this.tail = var7;
      return true;
   }

   /** consumer: drain one command into the reusable visitor. Returns false when empty. */
   public boolean poll(Visitor var1) {
      if (this.head == this.tail) {
         return false;
      } else {
         int var2 = this.head;
         this.head = (this.head + 1) % CAPACITY;
         var1.accept(this.opcode[var2], this.entityId[var2], this.slotA[var2], this.slotB[var2], this.intParam[var2], Float.intBitsToFloat(this.floatBits[var2]));
         return true;
      }
   }

   public int size() {
      return (this.tail - this.head + CAPACITY) % CAPACITY;
   }

   public int droppedCount() {
      return this.dropped;
   }

   public void clearForTest() {
      this.head = this.tail = 0;
      this.dropped = 0;
   }

   @FunctionalInterface
   public interface Visitor {
      void accept(int opcode, int entityId, int slotA, int slotB, int intParam, float floatParam);
   }
}
