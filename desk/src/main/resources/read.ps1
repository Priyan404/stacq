# Reads pictures with the reader built into Windows. Takes one path per line; answers with words and where they stand.
$ErrorActionPreference = 'Stop'
$utf = New-Object Text.UTF8Encoding $false
$in = New-Object IO.StreamReader ([Console]::OpenStandardInput()), $utf
$out = New-Object IO.StreamWriter ([Console]::OpenStandardOutput()), $utf
Add-Type -AssemblyName System.Runtime.WindowsRuntime
$null = [Windows.Storage.StorageFile, Windows.Storage, ContentType = WindowsRuntime]
$null = [Windows.Media.Ocr.OcrEngine, Windows.Foundation, ContentType = WindowsRuntime]
$null = [Windows.Graphics.Imaging.BitmapDecoder, Windows.Graphics, ContentType = WindowsRuntime]
$null = [Windows.Globalization.Language, Windows.Globalization, ContentType = WindowsRuntime]
$task = [System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object { $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation`1' } | Select-Object -First 1
function Await($what, $type) { $t = $task.MakeGenericMethod($type).Invoke($null, @($what)); $null = $t.Wait(30000); $t.Result }
$engine = $null
foreach ($l in 'en-US', 'en-GB', 'en-IN') { if (-not $engine) { try { $engine = [Windows.Media.Ocr.OcrEngine]::TryCreateFromLanguage((New-Object Windows.Globalization.Language $l)) } catch {} } }
if (-not $engine) { $engine = [Windows.Media.Ocr.OcrEngine]::TryCreateFromUserProfileLanguages() }
if ($engine) { $out.WriteLine('ready') } else { $out.WriteLine('none') }
$out.Flush()
$c = [Globalization.CultureInfo]::InvariantCulture
while ($null -ne ($path = $in.ReadLine())) {
    try {
        $file = Await ([Windows.Storage.StorageFile]::GetFileFromPathAsync($path)) ([Windows.Storage.StorageFile])
        $stream = Await ($file.OpenAsync([Windows.Storage.FileAccessMode]::Read)) ([Windows.Storage.Streams.IRandomAccessStream])
        try {
            $decoder = Await ([Windows.Graphics.Imaging.BitmapDecoder]::CreateAsync($stream)) ([Windows.Graphics.Imaging.BitmapDecoder])
            $picture = Await ($decoder.GetSoftwareBitmapAsync()) ([Windows.Graphics.Imaging.SoftwareBitmap])
            $found = Await ($engine.RecognizeAsync($picture)) ([Windows.Media.Ocr.OcrResult])
            $n = 0
            foreach ($line in $found.Lines) {
                foreach ($w in $line.Words) { $r = $w.BoundingRect; $out.WriteLine([string]::Format($c, "{0}`t{1:0}`t{2:0}`t{3:0}`t{4:0}`t{5}", $n, $r.X, $r.Y, $r.Width, $r.Height, $w.Text)) }
                $n++
            }
        } finally { $stream.Dispose() }
    } catch { $out.WriteLine('!' + ($_.Exception.Message -replace '\s+', ' ')) }
    $out.WriteLine('.')
    $out.Flush()
}
