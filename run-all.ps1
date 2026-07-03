# =============================================================
# run-all.ps1 - Start ALL E-Commerce microservices in sequence
# Usage: powershell -ExecutionPolicy Bypass -File .\run-all.ps1
#
# Uses "java -jar" (single JVM per service) instead of
# "mvn spring-boot:run" (two JVMs) to halve memory usage.
# Each service is capped at 256MB heap via -Xmx256m.
# =============================================================

$ErrorActionPreference = "Stop"
$ProjectRoot = $PSScriptRoot

Write-Host ""
Write-Host "======================================================" -ForegroundColor Cyan
Write-Host "  E-Commerce Platform - Starting All Services" -ForegroundColor Cyan
Write-Host "======================================================" -ForegroundColor Cyan
Write-Host ""

# Create logs directory
New-Item -ItemType Directory -Path "$ProjectRoot\logs" -Force | Out-Null

$services = @(
    @{ Name = "api-gateway";          Port = 8080; Dir = "api-gateway";          Jar = "api-gateway-1.0.0.jar" },
    @{ Name = "user-service";         Port = 8081; Dir = "user-service";         Jar = "user-service-1.0.0.jar" },
    @{ Name = "product-service";      Port = 8082; Dir = "product-service";      Jar = "product-service-1.0.0.jar" },
    @{ Name = "cart-service";         Port = 8083; Dir = "cart-service";         Jar = "cart-service-1.0.0.jar" },
    @{ Name = "order-service";        Port = 8084; Dir = "order-service";        Jar = "order-service-1.0.0.jar" },
    @{ Name = "inventory-service";    Port = 8085; Dir = "inventory-service";    Jar = "inventory-service-1.0.0.jar" },
    @{ Name = "payment-service";      Port = 8086; Dir = "payment-service";      Jar = "payment-service-1.0.0.jar" },
    @{ Name = "notification-service"; Port = 8087; Dir = "notification-service"; Jar = "notification-service-1.0.0.jar" }
)

foreach ($svc in $services) {
    $jarPath  = "$ProjectRoot\$($svc.Dir)\target\$($svc.Jar)"
    $logFile  = "$ProjectRoot\logs\$($svc.Name).log"

    if (-not (Test-Path $jarPath)) {
        Write-Host "  [SKIP] $($svc.Name) - JAR not found: $jarPath" -ForegroundColor DarkYellow
        continue
    }

    Write-Host "Starting $($svc.Name) on port $($svc.Port)..." -ForegroundColor Yellow

    # java -jar: single JVM, 256 MB max heap, bounded GC threads
    $jvmArgs = "-Xms64m -Xmx256m -XX:+UseSerialGC -Djava.security.egd=file:/dev/./urandom"
    Start-Process -FilePath "cmd.exe" `
        -ArgumentList "/c java $jvmArgs -jar `"$jarPath`" > `"$logFile`" 2>&1" `
        -WindowStyle Minimized

    Write-Host "  -> Started. Logs: $logFile" -ForegroundColor Green
    Start-Sleep -Seconds 8   # Stagger startup to avoid DB connection storms
}

Write-Host ""
Write-Host "======================================================" -ForegroundColor Cyan
Write-Host "  All services started! Waiting 60s for health..." -ForegroundColor Cyan
Write-Host "======================================================" -ForegroundColor Cyan
Start-Sleep -Seconds 60

Write-Host ""
Write-Host "Checking health endpoints..." -ForegroundColor Yellow
foreach ($svc in $services) {
    try {
        $response = Invoke-RestMethod -Uri "http://localhost:$($svc.Port)/actuator/health" -TimeoutSec 5
        $status = $response.status
        $color = if ($status -eq "UP") { "Green" } else { "Yellow" }
        Write-Host "  $($svc.Name): $status" -ForegroundColor $color
    } catch {
        Write-Host "  $($svc.Name): NOT RESPONDING yet (check logs\$($svc.Name).log)" -ForegroundColor Red
    }
}

Write-Host ""
Write-Host "======================================================" -ForegroundColor Cyan
Write-Host "  Dashboard URLs:" -ForegroundColor Cyan
Write-Host "  API Gateway: http://localhost:8080" -ForegroundColor White
Write-Host "  Kafka UI:    http://localhost:8090" -ForegroundColor White
Write-Host "  Prometheus:  http://localhost:9090" -ForegroundColor White
Write-Host "  Grafana:     http://localhost:3000  (admin/admin123)" -ForegroundColor White
Write-Host "  Swagger UI:  http://localhost:8081/api/v1/swagger-ui.html" -ForegroundColor White
Write-Host "======================================================" -ForegroundColor Cyan
Write-Host ""
