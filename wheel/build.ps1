param([string]$GameDir=$env:HYTALE_GAME_DIR)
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
    $run='build'
    New-Item -ItemType Directory -Force "$run/mods" | Out-Null
    $classes=Join-Path $run ('classes-'+[guid]::NewGuid())
    $sources=@('src/Evertool.java')
    javac -proc:none -encoding UTF-8 -cp $sdk -d $classes @sources src/SkillTips.java src/Progress.java src/Gameplay.java src/Panel.java src/Admin.java src/OreBlocks.java src/Feedback.java src/TierRise.java src/Skills.java src/Bond.java
    if($LASTEXITCODE){throw 'Compile failed'}
    jar --create --file "$run/mods/EvertoolPreview-0.9.3.jar" -C $classes . -C pack .
    if($LASTEXITCODE){throw 'Archive failed'}
} finally { Pop-Location }
