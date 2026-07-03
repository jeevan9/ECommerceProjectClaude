Set WshShell = CreateObject("WScript.Shell")
WshShell.Run "cmd /c java -Xms64m -Xmx256m -XX:+UseSerialGC -jar ""c:\Mani_April_29_2026\ECommerceProjectClaude\product-service\target\product-service-1.0.0.jar"" > ""c:\Mani_April_29_2026\ECommerceProjectClaude\logs\product-service.log"" 2>&1", 0, False
