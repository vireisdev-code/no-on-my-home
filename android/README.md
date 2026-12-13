# Aplicar a lista no próprio aparelho (Android, via adb root)

Sem acesso ao roteador, o bloqueio tem que morar **no aparelho**. Este diretório faz isso.

## Requisitos

- aparelho Android TV/box com `adb` habilitado e **root** disponível (`adb root` funciona em builds `userdebug`;
  em aparelho sem root, use um firewall de app como NetGuard/RethinkDNS e ignore estes scripts);
- `platform-tools` no PC (ou o script pega `adb` do PATH).

## Aplicar (do PC, um comando)

```bash
bash android/apply.sh 192.168.101.17            # aplica lists/ips.txt + lists/cidrs.txt
bash android/apply.sh 192.168.101.17 --clear    # remove
bash android/apply.sh 192.168.101.17 --dry-run  # mostra as regras sem aplicar
```

O script cria uma cadeia própria (`NOMH`) e a pendura em `OUTPUT` e `FORWARD` — não mexe nas regras do Android, então
`--clear` devolve o aparelho ao estado original sem risco.

Verificação:

```bash
adb shell "iptables -w -S NOMH | head"        # regras
adb shell "iptables -w -S OUTPUT | grep NOMH" # pendurada?
```

## Persistência depois do reboot — leia antes

Regras de `iptables` **vivem em memória**: somem no reboot. Neste projeto existem três caminhos, em ordem de
segurança:

| Caminho | Risco | Como |
|---|---|---|
| **Reaplicar após cada boot** (recomendado) | nenhum | `bash android/apply.sh <IP>` (1 comando, ~5 s) |
| Script de boot via `init.rc` em `/system/etc/init/` | **médio/alto**: erro de sintaxe em arquivo `.rc` impede o `init` de subir (boot loop sem recovery) | ver abaixo |
| Firewall de app (VPN local, sem root) | baixo | instalar NetGuard/RethinkDNS e importar `lists/ips.txt` |

O ganho do `init.rc` é pequeno perto do risco: os apps maliciosos já estão **desativados/removidos**, o DNS está
filtrado (AdGuard) e a lista só entra em jogo se algo religar aquele software. A recomendação do projeto é
**reaplicar quando precisar** ou usar firewall de app.

<details>
<summary>Se ainda quiser o serviço de boot (não recomendado)</summary>

```bash
# 1) o script precisa estar em /system (contexto SELinux system_file) — janela de escrita curta
adb shell "mount -o rw,remount /"
adb push android/nomh-boot.sh /system/bin/nomh-boot.sh      # contém: sh /data/local/tmp/android.sh apply
adb shell "chmod 755 /system/bin/nomh-boot.sh"
# 2) serviço no init (Sintaxe! Um erro aqui = boot loop)
adb shell 'cat > /system/etc/init/nomh.rc <<RCEOF
service nomh-block /system/bin/nomh-boot.sh
    class late_start
    user root
    group root
    oneshot
    disabled
on property:sys.boot_completed=1
    start nomh-block
RCEOF'
adb shell "restorecon /system/etc/init/nomh.rc /system/bin/nomh-boot.sh; sync"
adb shell "mount -o ro,remount /"
adb reboot
adb shell "logcat -d | grep nomh"    # confirmar que rodou
```

**Remover:** `adb shell "mount -o rw,remount / && rm /system/etc/init/nomh.rc /system/bin/nomh-boot.sh && sync && mount -o ro,remount /"` + reboot.
Se o aparelho não subir, só `fastboot`/flash da imagem resolve.
</details>

## Limites honestos

- Bloquear IP não impede um SDK de mudar de servidor. O que impede é o app estar desativado + DNS filtrado.
- Se o aparelho usa `OUTPUT` chain própria do fabricante com `-j ACCEPT` antes, a regra pode não pegar; use
  `iptables -w -I OUTPUT 1` (o script já insere no topo).
- IPv6: `formats/android.sh` cobre IPv4; se o aparelho tiver IPv6, adicione as regras em `ip6tables` para os
  endereços IPv6 listados (`data/entries.yaml`, `type: ipv6`).
