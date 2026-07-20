@echo off
setlocal EnableDelayedExpansion

for /L %%i in (1,1,1000) do (
    set /A priority=!RANDOM! %% 5
    curl -s -X POST http://localhost:8080/jobs ^
    -H "Content-Type: application/json" ^
    -d "{\"payload\":\"job-%%i\",\"priority\":!priority!}" > nul
)

echo Done!
