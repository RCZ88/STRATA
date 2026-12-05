/*
 * STRATA native launcher (RTX GPU selection, v2).
 *
 * Windows hybrid laptops pick the Intel integrated GPU for ordinary Java
 * processes because the JVM never declares a graphics preference.
 *
 * v2 hardening (v5.5): the NvOptimusEnablement / AmdPowerXpress exports only
 * work for the exe that CREATES the OpenGL window - and that is java.exe, not
 * this launcher. So the launcher now ALSO resolves the full path of the java
 * it is about to spawn and writes the Windows "Graphics performance
 * preference" (GpuPreference=2) for THAT path before starting it. The value
 * name must be the FULL exe path - a bare "java.exe" entry is ignored by
 * Windows, which is exactly why earlier builds kept landing on the iGPU.
 *
 *   NvOptimusEnablement                  = 0x00000001 (NVIDIA Optimus: prefer dGPU)
 *   AmdPowerXpressRequestHighPerformance = 0x00000001 (AMD PowerXpress: prefer dGPU)
 *   HKCU\...\UserGpuPreferences\<full java path> = "GpuPreference=2;"
 *
 * Build (Developer Command Prompt):  cl /O2 /Fe:StrataLauncher.exe StrataLauncher.c /link /SUBSYSTEM:CONSOLE
 * or MinGW-w64:                      gcc -O2 -municode -o StrataLauncher.exe StrataLauncher.c
 */
#include <windows.h>

/* The two driver hooks (read at process start, before main). */
__declspec(dllexport) DWORD NvOptimusEnablement = 0x00000001;
__declspec(dllexport) DWORD AmdPowerXpressRequestHighPerformance = 0x00000001;

/* Resolve "java" on the PATH to a full exe path (java.exe, then javaw.exe). */
static void resolveJava(wchar_t *out, int cap)
{
    wchar_t *found = NULL;
    int len = SearchPathW(NULL, L"java.exe", NULL, cap, out, &found);
    if (len > 0 && len < cap) return;
    lstrcpynW(out, L"java", cap); /* fallback: let CreateProcess search */
}

/* reg.exe add "HKCU\...\UserGpuPreferences" /v "<java path>" /t REG_SZ /d "GpuPreference=2;" /f */
static void writeGpuPreference(const wchar_t *javaPath)
{
    wchar_t cmd[4096];
    _snwprintf(cmd, 4096,
        L"reg.exe add \"HKCU\\Software\\Microsoft\\DirectX\\UserGpuPreferences\" /v \"%s\" /t REG_SZ /d \"GpuPreference=2;\" /f",
        javaPath);
    STARTUPINFOW si = { sizeof(si) };
    si.dwFlags = STARTF_USESHOWWINDOW;
    si.wShowWindow = SW_HIDE;
    PROCESS_INFORMATION pi;
    if (CreateProcessW(NULL, cmd, NULL, NULL, FALSE, 0, NULL, NULL, &si, &pi)) {
        WaitForSingleObject(pi.hProcess, 5000);
        CloseHandle(pi.hThread);
        CloseHandle(pi.hProcess);
    }
}

int wmain(int argc, wchar_t *argv[])
{
    wchar_t javaPath[1024];
    resolveJava(javaPath, 1024);

    /* Ask Windows for the high-performance adapter for THIS java (full path). */
    writeGpuPreference(javaPath);

    /* rebuild a "java ..." command line from our own arguments */
    wchar_t cmd[32768];
    _snwprintf(cmd, 32768, L"\"%s\" ", javaPath);
    for (int i = 1; i < argc && lstrlenW(cmd) < 32600; i++) {
        lstrcpynW(cmd + lstrlenW(cmd), argv[i], 512);
        if (i < argc - 1) lstrcpynW(cmd + lstrlenW(cmd), L" ", 2);
    }
    STARTUPINFOW si = { sizeof(si) };
    PROCESS_INFORMATION pi;
    if (!CreateProcessW(NULL, cmd, NULL, NULL, FALSE, 0, NULL, NULL, &si, &pi))
        return 1;
    WaitForSingleObject(pi.hProcess, INFINITE);
    DWORD rc = 0;
    GetExitCodeProcess(pi.hProcess, &rc);
    CloseHandle(pi.hThread);
    CloseHandle(pi.hProcess);
    return (int) rc;
}
