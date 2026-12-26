// OpenCraft Launcher 原生启动器（单文件 exe）
// 作用：双击即可启动，不需要 java 在 PATH 里，也不需要 .bat
// 1. 把内嵌的 OpenCraftLauncher.jar 释放到 %LOCALAPPDATA%\CCTV2007\
// 2. 自动寻找 java 21/25（优先 MC 自带运行时），用 javaw 无窗口启动
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Reflection;
using System.Windows.Forms;

public class OpenCraftExe
{
    const string JarName = "OpenCraftLauncher.jar";
    const string ResName = "OpenCraftLauncher.jar";

    [STAThread]
    public static void Main(string[] args)
    {
        try
        {
            string exeDir = Path.GetDirectoryName(Application.ExecutablePath);
            string jar = ExtractJar(exeDir);
            string java = FindJava(exeDir);
            if (java == null)
            {
                MessageBox.Show(
                    "没找到可用的 Java 运行时（需要 21 或更高）。\n\n" +
                    "解决办法（任选其一）：\n" +
                    "1. 安装 JDK 21 或 25： https://adoptium.net/\n" +
                    "2. 把 Minecraft 的运行时复制到本目录，形成 runtime\\bin\\javaw.exe\n" +
                    "   来源：%APPDATA%\\.minecraft\\runtime\\java-runtime-epsilon\n\n" +
                    "放好后重新双击 OpenCraft.exe 即可。",
                    "OpenCraft Launcher", MessageBoxButtons.OK, MessageBoxIcon.Error);
                return;
            }

            string extra = "";
            if (args != null && args.Length > 0)
                extra = " " + string.Join(" ", args);

            ProcessStartInfo psi = new ProcessStartInfo(java);
            psi.Arguments = "-jar \"" + jar + "\"" + extra;
            psi.WorkingDirectory = exeDir;
            psi.UseShellExecute = false;
            psi.CreateNoWindow = true;
            Process.Start(psi);
        }
        catch (Exception ex)
        {
            MessageBox.Show("启动失败：" + ex.Message, "OpenCraft Launcher",
                MessageBoxButtons.OK, MessageBoxIcon.Error);
        }
    }

    // 释放内嵌 jar：每次对比大小，变了就覆盖（更新 jar 不必重新打包 exe）
    // 另外：如果 update-pending 里有云端推送下来的新 jar，优先用它覆盖运行副本
    static string ExtractJar(string exeDir)
    {
        string dir = Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "CCTV2007");
        Directory.CreateDirectory(dir);
        string target = Path.Combine(dir, JarName);

        string pendingJar = Path.Combine(exeDir, "update-pending", JarName);
        if (File.Exists(pendingJar))
        {
            try
            {
                if (new FileInfo(pendingJar).Length > 1024)
                {
                    string ptmp = target + ".new";
                    File.Copy(pendingJar, ptmp, true);
                    for (int i = 0; i < 20; i++)
                    {
                        try
                        {
                            if (File.Exists(target)) File.Delete(target);
                            File.Move(ptmp, target);
                            File.Delete(pendingJar);
                            return target;
                        }
                        catch { System.Threading.Thread.Sleep(150); }
                    }
                }
            }
            catch { }
        }

        using (Stream s = Assembly.GetExecutingAssembly().GetManifestResourceStream(ResName))
        {
            if (s == null) throw new Exception("exe 里没有内嵌 jar，请用 编译exe.bat 重新打包");
            long len = s.Length;
            if (File.Exists(target) && new FileInfo(target).Length == len)
                return target;
            string tmp = target + ".tmp";
            using (FileStream fs = new FileStream(tmp, FileMode.Create, FileAccess.Write, FileShare.None))
                s.CopyTo(fs);
            if (File.Exists(target)) File.Delete(target);
            File.Move(tmp, target);
        }
        return target;
    }

    static string FindJava(string exeDir)
    {
        List<string> jars = new List<string>();

        jars.Add(Path.Combine(exeDir, @"runtime\bin\javaw.exe"));
        jars.Add(Path.Combine(exeDir, @"runtime\bin\java.exe"));

        string mc = Path.Combine(
            Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), ".minecraft", "runtime");
        AddRuntime(jars, Path.Combine(mc, @"java-runtime-epsilon\bin\javaw.exe"));
        AddRuntime(jars, Path.Combine(mc, @"java-runtime-delta\bin\javaw.exe"));
        AddRuntime(jars, Path.Combine(mc, @"java-runtime-gamma\bin\javaw.exe"));
        if (Directory.Exists(mc))
        {
            string[] dirs = Directory.GetDirectories(mc);
            Array.Sort(dirs);
            Array.Reverse(dirs);
            foreach (string d in dirs)
                AddRuntime(jars, Path.Combine(d, @"bin\javaw.exe"));
        }

        foreach (string baseDir in new string[] {
            @"C:\Program Files\Java", @"C:\Program Files\Eclipse Adoptium",
            @"C:\Program Files\Microsoft", @"C:\Program Files\Amazon Corretto",
            @"C:\Program Files\Zulu", @"C:\Program Files (x86)\Java" })
        {
            if (!Directory.Exists(baseDir)) continue;
            string[] dirs = Directory.GetDirectories(baseDir);
            Array.Sort(dirs);
            Array.Reverse(dirs);
            foreach (string d in dirs)
            {
                AddRuntime(jars, Path.Combine(d, @"bin\javaw.exe"));
                AddRuntime(jars, Path.Combine(d, @"jre\bin\javaw.exe"));
            }
        }

        string home = Environment.GetEnvironmentVariable("JAVA_HOME");
        if (!string.IsNullOrEmpty(home))
        {
            AddRuntime(jars, Path.Combine(home, @"bin\javaw.exe"));
            AddRuntime(jars, Path.Combine(home, @"jre\bin\javaw.exe"));
        }

        foreach (string p in (Environment.GetEnvironmentVariable("PATH") ?? "").Split(';'))
        {
            string t = p.Trim();
            if (t.Length == 0) continue;
            AddRuntime(jars, Path.Combine(t, "javaw.exe"));
            AddRuntime(jars, Path.Combine(t, "java.exe"));
        }

        foreach (string c in jars)
        {
            try
            {
                if (File.Exists(c)) return c;
            }
            catch { }
        }
        return null;
    }

    static void AddRuntime(List<string> list, string path)
    {
        if (!string.IsNullOrEmpty(path) && !list.Contains(path)) list.Add(path);
    }
}
