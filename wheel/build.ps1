param([switch]$Probe,[string]$GameDir=$env:HYTALE_GAME_DIR)
$ErrorActionPreference='Stop'
Push-Location $PSScriptRoot
try {
    $sdk=Join-Path $GameDir 'Server\HytaleServer.jar'
    $assets=Join-Path $GameDir 'Assets.zip'
    New-Item -ItemType Directory -Force 'pack/Common/UI/Custom/Pages' | Out-Null
    python zones.py
    if($LASTEXITCODE){throw 'Wheel layout failed'}
    python project_icons.py
    if($LASTEXITCODE){throw 'Projection failed'}
    java '-Djava.awt.headless=true' Radial.java
    if($LASTEXITCODE){throw 'Wheel render failed'}
    python assets.py $assets
    if($LASTEXITCODE){throw 'Export failed'}
    python tiers.py $assets
    if($LASTEXITCODE){throw 'Atlas layout failed'}
    java '-Djava.awt.headless=true' TierArt.java
    if($LASTEXITCODE){throw 'Texture render failed'}
    python morph.py
    if($LASTEXITCODE){throw 'Material morph validation failed'}
    python trails.py $assets
    if($LASTEXITCODE){throw 'Trail validation failed'}
    java '-Djava.awt.headless=true' UpgradePulse.java
    if($LASTEXITCODE){throw 'Upgrade sprites failed'}
    python speed.py $assets
    if($LASTEXITCODE){throw 'Attack speed variants failed'}
    python upgrades.py $assets
    if($LASTEXITCODE){throw 'Upgrades UI failed'}
    $run=if($Probe){'probe-093'}else{'smoke-093'}
    New-Item -ItemType Directory -Force "$run/mods" | Out-Null
    $classes=Join-Path $run ('classes-'+[guid]::NewGuid())
    $sources=@('src/Evertool.java')
    if($Probe){
        $source=Get-Content src/Evertool.java -Raw
        $source.Replace('private final ConcurrentHashMap','@Override protected void start(){ Probe.run(); } private final ConcurrentHashMap') | Set-Content "$run/Evertool.java" -Encoding utf8NoBOM
        $sources=@("$run/Evertool.java",'test/Probe.java','test/HoldTest.java')
    }
    javac -proc:none -encoding UTF-8 -cp $sdk -d $classes @sources src/SkillTips.java src/Progress.java src/Gameplay.java src/Panel.java src/Admin.java src/OreBlocks.java src/Feedback.java src/TierRise.java src/Skills.java src/Bond.java
    if($LASTEXITCODE){throw 'Compile failed'}
    jar --create --file "$run/mods/EvertoolPreview-0.9.3.jar" -C $classes . -C pack .
    if($LASTEXITCODE){throw 'Archive failed'}
    Set-Location $run
    java -XX:ActiveProcessorCount=4 -Xmx2500m -jar $sdk --assets $assets --disable-sentry --disable-file-watcher --auth-mode offline --bind 127.0.0.1:15548 --boot-command stop *> smoke.log
    $log=Get-Content smoke.log -Raw
    if($LASTEXITCODE -or $log -notmatch 'Enabled plugin Pedro:EvertoolPreview' -or $log -notmatch 'Hytale Server Booted!' -or $log -notmatch 'Shutdown completed!' -or $log -match 'Failed to validate asset'){throw 'Boot validation failed'}
    if($Probe -and ($log -notmatch 'EVERTOOL PROBE PASSED' -or $log -notmatch 'HOLD THRESHOLD PASSED')){throw 'Probe failed'}
    Select-String smoke.log -Pattern 'Enabled plugin Pedro|Booted!|Shutdown completed|PROBE PASSED|THRESHOLD PASSED'
} finally { Pop-Location }
