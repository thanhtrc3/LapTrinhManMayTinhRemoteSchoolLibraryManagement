param(
    [Parameter(Mandatory = $true)][string]$JavaHome,
    [Parameter(Mandatory = $true)][string]$ProjectRoot
)

$ErrorActionPreference = "Stop"
$ProjectRoot = (Resolve-Path $ProjectRoot).Path
$DistDir = Join-Path $ProjectRoot "dist\SchoolLibraryApp"
$TempDir = Join-Path $ProjectRoot "target\app-build"
$JarSrc = Join-Path $ProjectRoot "target\remote-school-library-management-1.0.0.jar"

if (-not (Test-Path $JarSrc)) {
    throw "Khong tim thay file JAR: $JarSrc"
}

$CscPath = "C:\Windows\Microsoft.NET\Framework64\v4.0.30319\csc.exe"
if (-not (Test-Path $CscPath)) {
    $CscPath = "C:\Windows\Microsoft.NET\Framework\v4.0.30319\csc.exe"
}
if (-not (Test-Path $CscPath)) {
    throw "Khong tim thay trinh bien dich Windows csc.exe (.NET Framework 4)."
}

# 1. Preserve existing runtime data/ and config.properties before cleaning output directory
New-Item -ItemType Directory -Force -Path $TempDir | Out-Null
$PreservedData = Join-Path $TempDir "preserved-data"
$PreservedConfig = Join-Path $TempDir "preserved-config.properties"
$ExistingData = Join-Path $DistDir "data"
$ExistingConfig = Join-Path $DistDir "config.properties"
$HasPreservedData = $false
$HasPreservedConfig = $false

if (Test-Path $ExistingData) {
    if (Test-Path $PreservedData) { Remove-Item -Recurse -Force $PreservedData }
    & robocopy $ExistingData $PreservedData /E /NFL /NDL /NJH /NJS /NC /NS | Out-Null
    if ($LASTEXITCODE -lt 8) { $HasPreservedData = $true }
}
if (Test-Path $ExistingConfig) {
    Copy-Item $ExistingConfig $PreservedConfig -Force
    $HasPreservedConfig = $true
}

if (Test-Path $DistDir) {
    try {
        Remove-Item -Recurse -Force $DistDir
    } catch {
        throw "Khong the xoa thu muc cu $DistDir. Hay dong LibraryServer.exe / LibraryClient.exe dang chay roi thu lai."
    }
}
New-Item -ItemType Directory -Force -Path (Join-Path $DistDir "app") | Out-Null

Copy-Item $JarSrc (Join-Path $DistDir "app\library.jar") -Force

# 2. Bundle portable Java runtime (prefer jlink if jmods available; otherwise copy JRE cleanly)
Write-Host "[2/4] Dang dong goi Java Runtime portable..."
$RuntimeDir = Join-Path $DistDir "runtime"
$JlinkExe = Join-Path $JavaHome "bin\jlink.exe"
$BaseJmod = Join-Path $JavaHome "jmods\java.base.jmod"

if ((Test-Path $JlinkExe) -and (Test-Path $BaseJmod)) {
    & $JlinkExe --add-modules java.base,java.desktop,java.logging --strip-debug --no-header-files --no-man-pages --output $RuntimeDir
    if ($LASTEXITCODE -ne 0) {
        throw "jlink that bai voi ma loi $LASTEXITCODE"
    }
} else {
    New-Item -ItemType Directory -Force -Path $RuntimeDir | Out-Null
    foreach ($sub in @("bin", "conf", "lib")) {
        $srcSub = Join-Path $JavaHome $sub
        if (Test-Path $srcSub) {
            $dstSub = Join-Path $RuntimeDir $sub
            & robocopy $srcSub $dstSub /E /NFL /NDL /NJH /NJS /NC /NS /XF "ct.sym" "src.zip" "*.lib" | Out-Null
            if ($LASTEXITCODE -ge 8) {
                throw "robocopy loi khi sao chep $sub (exit $LASTEXITCODE)"
            }
        }
    }
    $releaseFile = Join-Path $JavaHome "release"
    if (Test-Path $releaseFile) {
        Copy-Item $releaseFile (Join-Path $RuntimeDir "release") -Force
    }
}

# 3. Restore preserved data/ & config.properties (or copy seed data/ on first build)
$DataDst = Join-Path $DistDir "data"
$DataSrc = Join-Path $ProjectRoot "data"
if ($HasPreservedData) {
    Write-Host "[3/4] Dang giu nguyen du lieu hien co trong dist/SchoolLibraryApp/data/..."
    & robocopy $PreservedData $DataDst /E /NFL /NDL /NJH /NJS /NC /NS | Out-Null
    if ($LASTEXITCODE -ge 8) {
        throw "robocopy loi khi khoi phuc data/ (exit $LASTEXITCODE)"
    }
} elseif (Test-Path $DataSrc) {
    Write-Host "[3/4] Dang sao chep du lieu mau data/..."
    & robocopy $DataSrc $DataDst /E /NFL /NDL /NJH /NJS /NC /NS | Out-Null
    if ($LASTEXITCODE -ge 8) {
        throw "robocopy loi khi sao chep data/ (exit $LASTEXITCODE)"
    }
} else {
    Write-Host "[3/4] Khong co thu muc data/ san, app se tu khoi tao du lieu khi chay lan dau."
}
if ($HasPreservedConfig) {
    Copy-Item $PreservedConfig (Join-Path $DistDir "config.properties") -Force
}

# 4. Generate app icon (.ico with 64x64 PNG) & compile native Windows .exe launchers
Write-Host "[4/4] Dang tao bieu tuong va bien dich LibraryServer.exe + LibraryClient.exe..."
Add-Type -AssemblyName System.Drawing

$IconPath = Join-Path $TempDir "library.ico"
$bmp = New-Object System.Drawing.Bitmap(64, 64)
$g = [System.Drawing.Graphics]::FromImage($bmp)
$g.SmoothingMode = [System.Drawing.Drawing2D.SmoothingMode]::AntiAlias
$g.TextRenderingHint = [System.Drawing.Text.TextRenderingHint]::AntiAliasGridFit
$g.Clear([System.Drawing.Color]::Transparent)

# Rounded navy badge background
$bgBrush = New-Object System.Drawing.SolidBrush([System.Drawing.Color]::FromArgb(255, 29, 78, 168))
$path = New-Object System.Drawing.Drawing2D.GraphicsPath
$r = 14
$path.AddArc(2, 2, $r, $r, 180, 90)
$path.AddArc(62 - $r, 2, $r, $r, 270, 90)
$path.AddArc(62 - $r, 62 - $r, $r, $r, 0, 90)
$path.AddArc(2, 62 - $r, $r, $r, 90, 90)
$path.CloseFigure()
$g.FillPath($bgBrush, $path)

# Simple crisp book icon inside
$whiteBrush = New-Object System.Drawing.SolidBrush([System.Drawing.Color]::White)
$accentBrush = New-Object System.Drawing.SolidBrush([System.Drawing.Color]::FromArgb(255, 191, 219, 254))
$g.FillRectangle($whiteBrush, 14, 13, 36, 26)
$g.FillRectangle($accentBrush, 31, 13, 2, 26)
$linePen = New-Object System.Drawing.Pen([System.Drawing.Color]::FromArgb(255, 29, 78, 168), 2)
$g.DrawLine($linePen, 18, 20, 28, 20)
$g.DrawLine($linePen, 18, 26, 28, 26)
$g.DrawLine($linePen, 36, 20, 46, 20)
$g.DrawLine($linePen, 36, 26, 46, 26)

# Bold "LIB" label at bottom
$font = New-Object System.Drawing.Font("Segoe UI", 11, [System.Drawing.FontStyle]::Bold)
$sf = New-Object System.Drawing.StringFormat
$sf.Alignment = [System.Drawing.StringAlignment]::Center
$g.DrawString("LIB", $font, $whiteBrush, (New-Object System.Drawing.RectangleF(0, 41, 64, 20)), $sf)

$pngStream = New-Object System.IO.MemoryStream
$bmp.Save($pngStream, [System.Drawing.Imaging.ImageFormat]::Png)
$pngBytes = $pngStream.ToArray()
$g.Dispose(); $bmp.Dispose(); $bgBrush.Dispose(); $whiteBrush.Dispose(); $accentBrush.Dispose(); $linePen.Dispose(); $font.Dispose()

# Wrap PNG in standard single-entry Windows ICO container
$icoStream = New-Object System.IO.MemoryStream
$bw = New-Object System.IO.BinaryWriter($icoStream)
$bw.Write([UInt16]0)   # Reserved
$bw.Write([UInt16]1)   # Type = ICO
$bw.Write([UInt16]1)   # Image count
$bw.Write([Byte]64)    # Width
$bw.Write([Byte]64)    # Height
$bw.Write([Byte]0)     # Color count
$bw.Write([Byte]0)     # Reserved
$bw.Write([UInt16]1)   # Color planes
$bw.Write([UInt16]32)  # Bits per pixel
$bw.Write([UInt32]$pngBytes.Length)
$bw.Write([UInt32]22)  # Offset (6 + 16)
$bw.Write($pngBytes)
$bw.Flush()
[System.IO.File]::WriteAllBytes($IconPath, $icoStream.ToArray())
$bw.Dispose(); $icoStream.Dispose()

# C# source for LibraryClient.exe (GUI - no console window)
$ClientCs = Join-Path $TempDir "LibraryClientLauncher.cs"
@'
using System;
using System.Diagnostics;
using System.IO;
using System.Text;
using System.Windows.Forms;

static class LibraryClientLauncher
{
    [STAThread]
    static int Main(string[] args)
    {
        string baseDir = AppDomain.CurrentDomain.BaseDirectory;
        string javaw = Path.Combine(baseDir, "runtime", "bin", "javaw.exe");
        string jar = Path.Combine(baseDir, "app", "library.jar");

        if (!File.Exists(javaw) || !File.Exists(jar))
        {
            MessageBox.Show(
                "Thieu tep runtime\\bin\\javaw.exe hoac app\\library.jar.\nHay giu nguyen cau truc thu muc SchoolLibraryApp.",
                "Remote School Library Client",
                MessageBoxButtons.OK,
                MessageBoxIcon.Error
            );
            return 1;
        }

        StringBuilder argBuilder = new StringBuilder("-Dfile.encoding=UTF-8 -cp \"app\\library.jar\" com.library.client.ClientMain");
        foreach (string a in args)
        {
            argBuilder.Append(" \"").Append(a.Replace("\"", "\\\"")).Append("\"");
        }

        try
        {
            ProcessStartInfo psi = new ProcessStartInfo(javaw, argBuilder.ToString());
            psi.WorkingDirectory = baseDir;
            psi.UseShellExecute = false;
            Process.Start(psi);
            return 0;
        }
        catch (Exception ex)
        {
            MessageBox.Show(
                "Khong the khoi chay LibraryClient:\n" + ex.Message,
                "Remote School Library Client",
                MessageBoxButtons.OK,
                MessageBoxIcon.Error
            );
            return 1;
        }
    }
}
'@ | Set-Content -Encoding UTF8 $ClientCs

# C# source for LibraryServer.exe (Console with UTF-8 logs)
$ServerCs = Join-Path $TempDir "LibraryServerLauncher.cs"
@'
using System;
using System.Diagnostics;
using System.IO;
using System.Text;

static class LibraryServerLauncher
{
    static int Main(string[] args)
    {
        Console.Title = "Remote School Library Server";
        try
        {
            Console.OutputEncoding = Encoding.UTF8;
            Console.InputEncoding = Encoding.UTF8;
        }
        catch { }

        string baseDir = AppDomain.CurrentDomain.BaseDirectory;
        string java = Path.Combine(baseDir, "runtime", "bin", "java.exe");
        string jar = Path.Combine(baseDir, "app", "library.jar");

        if (!File.Exists(java) || !File.Exists(jar))
        {
            Console.WriteLine("[LOI] Thieu runtime\\bin\\java.exe hoac app\\library.jar.");
            Console.WriteLine("Nhan Enter de dong...");
            Console.ReadLine();
            return 1;
        }

        StringBuilder argBuilder = new StringBuilder(
            "-Dfile.encoding=UTF-8 -Dsun.stdout.encoding=UTF-8 -Dsun.stderr.encoding=UTF-8 -cp \"app\\library.jar\" com.library.server.ServerMain"
        );
        foreach (string a in args)
        {
            argBuilder.Append(" \"").Append(a.Replace("\"", "\\\"")).Append("\"");
        }

        Stopwatch sw = Stopwatch.StartNew();
        try
        {
            ProcessStartInfo psi = new ProcessStartInfo(java, argBuilder.ToString());
            psi.WorkingDirectory = baseDir;
            psi.UseShellExecute = false;
            using (Process proc = Process.Start(psi))
            {
                Console.CancelKeyPress += (sender, e) =>
                {
                    e.Cancel = true;
                    try { if (!proc.HasExited) proc.Kill(); } catch { }
                };
                proc.WaitForExit();
                sw.Stop();
                if (proc.ExitCode != 0 || sw.ElapsedMilliseconds < 2000)
                {
                    Console.WriteLine();
                    Console.WriteLine("Server da dung (exit=" + proc.ExitCode + "). Nhan Enter de dong cua so...");
                    Console.ReadLine();
                }
                return proc.ExitCode;
            }
        }
        catch (Exception ex)
        {
            Console.WriteLine("[LOI] Khong the khoi chay Server: " + ex.Message);
            Console.WriteLine("Nhan Enter de dong...");
            Console.ReadLine();
            return 1;
        }
    }
}
'@ | Set-Content -Encoding UTF8 $ServerCs

$ClientExe = Join-Path $DistDir "LibraryClient.exe"
$ServerExe = Join-Path $DistDir "LibraryServer.exe"

& $CscPath /nologo /optimize+ /target:winexe "/win32icon:$IconPath" /r:System.Windows.Forms.dll "/out:$ClientExe" $ClientCs
if ($LASTEXITCODE -ne 0) { throw "Bien dich LibraryClient.exe that bai." }

& $CscPath /nologo /optimize+ /target:exe "/win32icon:$IconPath" "/out:$ServerExe" $ServerCs
if ($LASTEXITCODE -ne 0) { throw "Bien dich LibraryServer.exe that bai." }

# Clean temp build artifacts
Remove-Item -Recurse -Force $TempDir -ErrorAction SilentlyContinue

$TotalMb = [math]::Round(((Get-ChildItem $DistDir -Recurse -File | Measure-Object Length -Sum).Sum / 1MB), 1)
Write-Host ""
Write-Host "[OK] Dong goi app portable thanh cong!"
Write-Host "     Thu muc app : $DistDir ($TotalMb MB)"
Write-Host "     Server      : $ServerExe"
Write-Host "     Client      : $ClientExe"
