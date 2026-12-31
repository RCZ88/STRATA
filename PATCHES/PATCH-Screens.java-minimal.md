# RECOVER + PATCH Screens.java (REQUIRED - the first R41 zip broke it)

The first R41 zip full-file replaced `Screens.java` with an older snapshot and
wiped the R40 additions your tree uses (`consoleSuggestionCount()`,
`consoleCommandText()`, `kbCancelRebind()`, host wiring) - that caused the
29 compile errors. Restore YOUR Screens.java, then apply the weapon-catalog
fix ONLY if it is still missing:

## Step 1 - restore your Screens.java

```bash
cd ~/IdeaProjects/MinecraftClone
git checkout -- src/main/java/bf/ui/prod/Screens.java
```

(If the file is not git-tracked, restore it from your editor's local history
and skip Step 2 - your copy already contains the fix.)

## Step 2 - check / apply the weapon-catalog fix

```bash
grep -n "catalog.size() < 90\|id < 8192" src/main/java/bf/ui/prod/Screens.java
```

- **No output** -> the fix is already in your file. Done.
- **A line appears** -> open the file, find that loop inside `bindInventory()`
  and replace the ONE line

```java
                for (int id = 1; id < 8192 && catalog.size() < 90; id++) {
```

with

```java
                for (int id = 1; id < 16384; id++) {
```

That removes the 90-entry cap that filled the catalog with low registry ids
before ever reaching the STRATA weapon ids at 5000+, and covers the
registry's full id range.

## Step 3 - clean rebuild (the "registry" crash)

The failed compile left MIXED class files (new GpuPrefs without the methods
your old classes call - that is exactly what the
`RuntimeException: registry` at boot was: old SettingsRegistry invoking the
missing `GpuPrefs.saveLinux`). Purge and rebuild:

```bash
rm -rf build/classes
./PLAY_LINUX.sh        # auto-compiles from src/main/java, then launches on the RTX
```
