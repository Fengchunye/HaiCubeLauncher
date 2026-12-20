using System;
using System.ComponentModel;
using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Reflection;
using System.Runtime.InteropServices;
using System.Text;
using System.Threading;
using System.Windows.Forms;

namespace HaiCubeLauncherBootstrap
{
    internal static class Program
    {
        private const string EngineKey = "__ENGINE_KEY__";
        private const string PayloadResource = "hcl-payload.zip";
        private const string InnerExe = "HaiCubeLauncher.exe";
        private const string EngineRootEnv = "HCL_DESKTOP_ENGINE_ROOT";
        private const string ExeDirEnv = "HCL_DESKTOP_EXE_DIR";
        private const string SingleExeEnv = "HCL_DESKTOP_SINGLE_EXE";

        [StructLayout(LayoutKind.Sequential, CharSet = CharSet.Unicode)]
        private struct STARTUPINFO
        {
            public int cb;
            public string lpReserved;
            public string lpDesktop;
            public string lpTitle;
            public int dwX;
            public int dwY;
            public int dwXSize;
            public int dwYSize;
            public int dwXCountChars;
            public int dwYCountChars;
            public int dwFillAttribute;
            public int dwFlags;
            public short wShowWindow;
            public short cbReserved2;
            public IntPtr lpReserved2;
            public IntPtr hStdInput;
            public IntPtr hStdOutput;
            public IntPtr hStdError;
        }

        [StructLayout(LayoutKind.Sequential)]
        private struct PROCESS_INFORMATION
        {
            public IntPtr hProcess;
            public IntPtr hThread;
            public int dwProcessId;
            public int dwThreadId;
        }

        [DllImport("kernel32.dll", CharSet = CharSet.Unicode, SetLastError = true)]
        private static extern bool SetEnvironmentVariableW(string name, string value);

        [DllImport("kernel32.dll", CharSet = CharSet.Unicode, SetLastError = true)]
        private static extern bool CreateProcessW(
            string applicationName,
            StringBuilder commandLine,
            IntPtr processAttributes,
            IntPtr threadAttributes,
            bool inheritHandles,
            uint creationFlags,
            IntPtr environment,
            string currentDirectory,
            ref STARTUPINFO startupInfo,
            out PROCESS_INFORMATION processInformation
        );

        [DllImport("kernel32.dll", SetLastError = true)]
        private static extern bool CloseHandle(IntPtr handle);

        [STAThread]
        private static int Main(string[] args)
        {
            bool extractOnly = false;
            for (int index = 0; index < args.Length; index++)
            {
                if (string.Equals(args[index], "--extract-only", StringComparison.OrdinalIgnoreCase))
                {
                    extractOnly = true;
                    break;
                }
            }

            try
            {
                string engineDir = EnsureEngine();
                if (extractOnly) return 0;

                string innerExe = Path.Combine(engineDir, InnerExe);
                // ProcessStartInfo.EnvironmentVariables throws on this .NET
                // Framework when the inherited environment contains both
                // NO_PROXY and no_proxy. Create the child natively instead and
                // let it inherit our sanitized additions directly.
                if (!SetEnvironmentVariableW(ExeDirEnv, Application.StartupPath))
                {
                    throw new Win32Exception(Marshal.GetLastWin32Error());
                }
                if (!SetEnvironmentVariableW(SingleExeEnv, Application.ExecutablePath))
                {
                    throw new Win32Exception(Marshal.GetLastWin32Error());
                }
                STARTUPINFO startupInfo = new STARTUPINFO();
                startupInfo.cb = Marshal.SizeOf(typeof(STARTUPINFO));
                PROCESS_INFORMATION processInfo;
                StringBuilder commandLine = new StringBuilder("\"" + innerExe + "\"");
                if (!CreateProcessW(
                    innerExe,
                    commandLine,
                    IntPtr.Zero,
                    IntPtr.Zero,
                    false,
                    0,
                    IntPtr.Zero,
                    engineDir,
                    ref startupInfo,
                    out processInfo
                ))
                {
                    throw new Win32Exception(Marshal.GetLastWin32Error());
                }
                CloseHandle(processInfo.hThread);
                CloseHandle(processInfo.hProcess);
                return 0;
            }
            catch (Exception error)
            {
                WriteErrorLog(error);
                MessageBox.Show(
                    "HaiCubeLauncher 启动失败：\n" + error.Message,
                    "HaiCubeLauncher",
                    MessageBoxButtons.OK,
                    MessageBoxIcon.Error
                );
                return 1;
            }
        }

        private static string EnsureEngine()
        {
            string engineRoot = Environment.GetEnvironmentVariable(EngineRootEnv);
            if (string.IsNullOrWhiteSpace(engineRoot))
            {
                engineRoot = Path.Combine(
                    Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
                    "HaiCubeLauncher",
                    "engine"
                );
            }
            if (string.IsNullOrWhiteSpace(engineRoot))
            {
                engineRoot = Path.Combine(Path.GetTempPath(), "HaiCubeLauncher", "engine");
            }

            engineRoot = Path.GetFullPath(engineRoot);
            string engineDir = Path.Combine(engineRoot, EngineKey);
            if (EngineLooksReady(engineDir)) return engineDir;
            Directory.CreateDirectory(engineRoot);

            using (Mutex mutex = new Mutex(false, "Local\\HaiCubeLauncher.Bootstrap." + EngineKey))
            {
                bool acquired = false;
                try
                {
                    acquired = mutex.WaitOne(TimeSpan.FromSeconds(90));
                    if (!acquired) throw new TimeoutException("等待启动引擎解压超时");
                    if (EngineLooksReady(engineDir)) return engineDir;

                    string temporary = engineDir + ".tmp-" + Process.GetCurrentProcess().Id;
                    try
                    {
                        if (Directory.Exists(temporary)) Directory.Delete(temporary, true);
                        Directory.CreateDirectory(temporary);
                        using (Stream stream = Assembly.GetExecutingAssembly().GetManifestResourceStream(PayloadResource))
                        {
                            if (stream == null) throw new InvalidOperationException("单文件启动器缺少内置程序数据");
                            using (ZipArchive archive = new ZipArchive(stream, ZipArchiveMode.Read))
                            {
                                archive.ExtractToDirectory(temporary);
                            }
                        }
                        if (Directory.Exists(engineDir)) Directory.Delete(engineDir, true);
                        Directory.Move(temporary, engineDir);
                    }
                    finally
                    {
                        if (Directory.Exists(temporary))
                        {
                            try { Directory.Delete(temporary, true); } catch { }
                        }
                    }

                    if (!EngineLooksReady(engineDir)) throw new InvalidOperationException("单文件启动器解压不完整");
                    return engineDir;
                }
                finally
                {
                    if (acquired) mutex.ReleaseMutex();
                }
            }
        }

        private static bool EngineLooksReady(string directory)
        {
            return File.Exists(Path.Combine(directory, InnerExe))
                && Directory.Exists(Path.Combine(directory, "app"))
                && Directory.Exists(Path.Combine(directory, "runtime"));
        }

        private static void WriteErrorLog(Exception error)
        {
            try
            {
                string directory = Path.Combine(
                    Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
                    "HaiCubeLauncher"
                );
                Directory.CreateDirectory(directory);
                File.AppendAllText(
                    Path.Combine(directory, "bootstrap-error.log"),
                    string.Format("[{0}] {1}{2}", DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss"), error, Environment.NewLine)
                );
            }
            catch
            {
            }
        }
    }
}
