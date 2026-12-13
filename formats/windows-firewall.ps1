# gerado por tools/build.py — NAO EDITE A MAO (edite data/entries.yaml)
# PowerShell (admin): bloqueia saida do Windows para esses destinos
$ips = @(
  "101.47.136.26"
  "117.55.199.202"
  "135.148.233.189"
  "145.223.161.51"
  "150.109.14.11"
  "208.92.158.20"
  "40.160.11.26"
  "40.160.50.86"
  "43.102.213.84"
  "43.102.227.139"
  "43.102.25.44"
  "43.102.3.250"
  "43.116.106.73"
  "43.116.44.83"
  "43.116.69.52"
  "43.116.71.191"
  "43.117.144.161"
  "43.159.147.245"
  "43.173.109.64"
  "47.251.105.207"
  "47.251.5.25"
  "47.251.54.180"
  "47.251.69.129"
  "47.88.27.122"
)
foreach ($ip in $ips) {
  New-NetFirewallRule -DisplayName "no-on-my-home $ip" -Direction Outbound `
    -RemoteAddress $ip -Action Block -Profile Any -ErrorAction SilentlyContinue | Out-Null
}
Write-Host "no-on-my-home: $($ips.Count) regras"
