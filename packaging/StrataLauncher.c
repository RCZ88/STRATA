/*
 * STRATA native launcher stub (Phase 1.1 - RTX GPU selection).
 *
 * Windows hybrid laptops pick the Intel integrated GPU for ordinary Java
 * processes because the JVM never declares a graphics preference. The NVIDIA
 * and AMD drivers read these process-start exports:
 *
 *   NvOptimusEnablement             = 0x00000001  (NVIDIA Optimus: prefer dGPU)
 *   AmdPowerXpressRequestHighPerformance = 1     (AMD PowerXpress: prefer dGPU)
 *
 * A launcher exe that exports them makes every packaged run default to the
 * discrete adapter WITHOUT any per-user registry editing. Build with the MSVC
 * x64 toolchain (see build-launcher.cmd), then point jpackage at the binary
 * with --icon/--input (jpackage-config.txt).
 *
 * The launcher simply sets the exports and hands the command line to java:
 *   StrataLauncher.exe [jvm args...] -> java [jvm args...] -jar strata.jar
 * (the arguments are forwarded verbatim - see lstrcpyn loop below).
 */
#include <windows.h>

/* The two driver hooks (read at process start, before main). */
__declspec(dllexport) DWORD NvOptimusEnablement = 0x00000001;
__declspec(dllexport) DWORD AmdPowerXpressRequestHighPerformance = 0x00000001;

int wmain(int argc, wchar_t *argv[])
{
    /* rebuild a "java ..." command line from our own arguments */
    wchar_t cmd[32768];
    lstrcpynW(cmd, L"java ", 32768);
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
