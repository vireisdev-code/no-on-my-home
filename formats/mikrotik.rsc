# gerado por tools/build.py — NAO EDITE A MAO (edite data/entries.yaml)
# MikroTik RouterOS: cole no terminal (address-list + regra de firewall)
/ip firewall address-list
add address=47.88.27.122 list=no-on-my-home comment="backend Alibaba.com LLC"
add address=47.251.69.129 list=no-on-my-home comment="backend Alibaba Cloud - US"
add address=47.251.54.180 list=no-on-my-home comment="backend Alibaba Cloud - US"
add address=47.251.5.25 list=no-on-my-home comment="backend Alibaba Cloud - US"
add address=40.160.50.86 list=no-on-my-home comment="payload OVH US LLC"
add address=40.160.11.26 list=no-on-my-home comment="payload OVH US LLC"
add address=135.148.233.189 list=no-on-my-home comment="payload OVH US LLC"
add address=43.116.106.73 list=no-on-my-home comment="proxy-relay Alibaba.com LLC"
add address=43.116.71.191 list=no-on-my-home comment="proxy-relay Alibaba.com LLC"
add address=43.116.69.52 list=no-on-my-home comment="proxy-relay Alibaba.com LLC"
add address=43.116.44.83 list=no-on-my-home comment="proxy-relay Alibaba.com Singapore "
add address=43.117.144.161 list=no-on-my-home comment="proxy-relay Alibaba.com LLC"
add address=43.159.147.245 list=no-on-my-home comment="proxy-relay Tencent Cloud Computin"
add address=43.173.109.64 list=no-on-my-home comment="proxy-relay Tencent Cloud Computin"
add address=43.102.227.139 list=no-on-my-home comment="proxy-relay Alibaba.com LLC"
add address=43.102.3.250 list=no-on-my-home comment="proxy-relay Alibaba.com LLC"
add address=43.102.213.84 list=no-on-my-home comment="proxy-relay Alibaba.com LLC"
add address=43.102.25.44 list=no-on-my-home comment="proxy-relay Alibaba.com LLC"
add address=101.47.136.26 list=no-on-my-home comment="proxy-relay Shanghai Great Wall Br"
add address=145.223.161.51 list=no-on-my-home comment="proxy-relay Royal FloraHolland"
add address=150.109.14.11 list=no-on-my-home comment="proxy-relay Aceville Pte.ltd"
add address=208.92.158.20 list=no-on-my-home comment="proxy-relay Communications"
add address=117.55.199.202 list=no-on-my-home comment="proxy-relay Wijnand Schouten"
add address=128.14.216.0/24 list=no-on-my-home comment="proxy-relay "
add address=107.151.196.0/23 list=no-on-my-home comment="proxy-relay "
add address=103.247.20.0/24 list=no-on-my-home comment="proxy-relay "
add address=47.251.105.207 list=no-on-my-home comment="backend Alibaba Cloud - US"
/ip firewall filter
add action=drop chain=forward comment="no-on-my-home" src-address-list=no-on-my-home
add action=drop chain=output comment="no-on-my-home" dst-address-list=no-on-my-home
