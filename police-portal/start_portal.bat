@echo off
echo Starting HopeConnect Police Portal on http://localhost:8085 ...
start "" "http://localhost:8085"
python -m http.server 8085 --directory "%~dp0"
