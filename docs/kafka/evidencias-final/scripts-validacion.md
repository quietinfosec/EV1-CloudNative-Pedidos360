# Comprobación de scripts — 2026-11-09

- PowerShell: parser `System.Management.Automation.Language.Parser.ParseFile` sobre `scripts/kafka-*.ps1`: siete archivos sin errores sintácticos (`kafka-down`, `kafka-lag`, `kafka-load-status`, `kafka-load-up`, `kafka-retention`, `kafka-status`, `kafka-up`). No se ejecutó el flujo completo de estos scripts durante la validación final.
- Git Bash: `& 'C:\Program Files\Git\bin\bash.exe' -n scripts/kafka-up.sh scripts/kafka-down.sh scripts/kafka-status.sh scripts/demo-up.sh` terminó con código 0; solo valida sintaxis.
- Git Bash: `& 'C:\Program Files\Git\bin\bash.exe' -lc 'command -v docker; docker compose -f docker-compose.kafka-load.yml --profile test config --quiet'` terminó con código 0 y localizó Docker Desktop. No prueba arranque, shutdown ni gestión de topics desde Bash.
- `git diff --check`: código 0; no inspecciona archivos no rastreados.
- Riesgo previo detectado en `scripts/demo-up.sh:92-99`: elimina contenedores `pedidos360-*` si pertenecen a otro proyecto Compose. No ejecutar sobre recursos de terceros sin revisar. La validación no ejecutó ese script ni eliminó recursos.
