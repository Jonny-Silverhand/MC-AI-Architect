param(
    [string]$Game = $(if (Test-Path -LiteralPath "$PSScriptRoot\local\game.txt") { (Get-Content -Raw -Encoding UTF8 -LiteralPath "$PSScriptRoot\local\game.txt").Trim() } else { "$env:APPDATA\.minecraft" }),
    [string]$Jdk = "$env:APPDATA\.minecraft\runtime\java-runtime-gamma-snapshot"
)
$ErrorActionPreference = 'Stop'
$out = Join-Path $PSScriptRoot 'build'
$package = Join-Path $PSScriptRoot 'dist'
$classes = Join-Path $out ('classes-' + [guid]::NewGuid().ToString('N').Substring(0,8))
$testOut = Join-Path $out 'test'
foreach ($dir in @($classes, $testOut, $package)) {
    [void][IO.Directory]::CreateDirectory($dir)
}
$lib = Join-Path $Game 'libraries'
$libraries = @(
    'net/minecraftforge/forge/1.20.1-47.4.10/forge-1.20.1-47.4.10-client.jar',
    'net/minecraftforge/forge/1.20.1-47.4.10/forge-1.20.1-47.4.10-universal.jar',
    'net/minecraft/client/1.20.1-20230612.114412/client-1.20.1-20230612.114412-srg.jar',
    'net/minecraftforge/fmlcore/1.20.1-47.4.10/fmlcore-1.20.1-47.4.10.jar',
    'net/minecraftforge/fmlloader/1.20.1-47.4.10/fmlloader-1.20.1-47.4.10.jar',
    'net/minecraftforge/javafmllanguage/1.20.1-47.4.10/javafmllanguage-1.20.1-47.4.10.jar',
    'net/minecraftforge/eventbus/6.0.5/eventbus-6.0.5.jar',
    'net/minecraftforge/mergetool/1.1.5/mergetool-1.1.5-api.jar',
    'net/minecraftforge/forgespi/7.0.1/forgespi-7.0.1.jar',
    'com/mojang/brigadier/1.1.8/brigadier-1.1.8.jar',
    'com/mojang/datafixerupper/6.0.8/datafixerupper-6.0.8.jar',
    'com/google/code/gson/gson/2.10/gson-2.10.jar',
    'com/google/guava/guava/31.1-jre/guava-31.1-jre.jar',
    'it/unimi/dsi/fastutil/8.5.9/fastutil-8.5.9.jar',
    'org/joml/joml/1.10.5/joml-1.10.5.jar',
    'org/slf4j/slf4j-api/2.0.1/slf4j-api-2.0.1.jar',
    'com/mojang/authlib/4.0.43/authlib-4.0.43.jar'
) | ForEach-Object {
    $file = Join-Path $lib $_
    if (!(Test-Path -LiteralPath $file)) {throw "Missing library $file"}
    $file
}
$cp = $libraries -join ';'
$cli = Get-Command codex.exe -ErrorAction SilentlyContinue
if ($cli -and $cli.Source -like "$env:ProgramFiles\WindowsApps\OpenAI.Codex_*\app\resources\codex.exe") {
    [IO.File]::WriteAllText((Join-Path $classes 'mcai-cli.path'), $cli.Source)
}
& node.exe "$PSScriptRoot\test\demo.mjs"
if ($LASTEXITCODE) {throw 'Offline planner tests failed'}
$source = (Get-ChildItem -LiteralPath "$PSScriptRoot\src\java" -Recurse -Filter '*.java').FullName
$tests = (Get-ChildItem -LiteralPath "$PSScriptRoot\test" -Filter '*.java').FullName
& "$Jdk\bin\javac.exe" -encoding UTF-8 -proc:none --release 17 -cp $cp -d $classes $source
if ($LASTEXITCODE) {throw 'Compile failed'}
& "$Jdk\bin\javac.exe" -encoding UTF-8 -proc:none --release 17 -cp "$classes;$cp" -d $testOut $tests
if ($LASTEXITCODE) {throw 'Tests did not compile'}
& "$Jdk\bin\java.exe" -ea -cp "$testOut;$classes;$cp" village.WorkshopTest "$out\demo\plan.json"
if ($LASTEXITCODE) {throw 'Tests failed'}
$jar = Join-Path $package 'mcai-village-1.20.1-1.4.0.jar'
& "$Jdk\bin\jar.exe" --create --file $jar -C $classes . -C "$PSScriptRoot\src\resources" .
if ($LASTEXITCODE) {throw 'Packaging failed'}
Get-FileHash -LiteralPath $jar
