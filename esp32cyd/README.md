# DayOS para ESP32-2432S028R ("Cheap Yellow Display")

Interface inspirada no iOS 27 (vidro / Liquid Glass) para a placa de 2,8" 240x320 com toque resistivo. Feita com LVGL.

**Status honesto:** compila no CI e as telas foram conferidas num simulador de PC, mas **não foi testado numa placa real**.

## Launchers (escolha em Ajustes)
- **Vidro**: relógio e widget de luz em painéis de vidro, dock e biblioteca de apps (deslize para o lado).
- **Cartões**: carrossel de cartões grandes.
- **Tsundere**: a Mei-chan (personagem original) reage ao toque, fala e pisca. Toque na cabeça dela; 3 toques rápidos e ela explode.

- **One UI**: estilo One UI 9: relógio grande, anel de luz, Finder (busca) e dock de vidro. Deslize de cima pra baixo (painel rápido com brilho e atalhos) ou de baixo pra cima (gaveta de apps). Na primeira vez abre uma configuração inicial: Olá, Wi-Fi (real), conta Google e impressão digital (**só visuais**: nada é pedido nem salvo e a placa não tem leitor). Dá pra refazer em Ajustes.

## Apps
Relógio + cronômetro, calculadora, luz RGB (LED da placa e lâmpada na tela), desenho, bolhas (jogo), sensor de luz (com brilho automático), sobre, ajustes (transparência do vidro, brilho, papel de parede, inverter cores, girar tela, calibrar toque, Wi-Fi com teclado).

## Gravar
Baixe o `.bin` da release `dayos-latest` e grave em **0x0**:
`esptool.py --chip esp32 write_flash 0x0 dayos-cyd_ili9341.bin` (ou use o esptool-js no Chrome).
Dois arquivos porque a placa vem com dois controladores de tela:
- `cyd_ili9341`: versão com 1 USB.
- `cyd_st7789`: versão com 2 USB (micro + USB-C).
Se a tela ficar branca, apagada ou com cores estranhas, grave o outro. Cores invertidas: Ajustes > Inverter cores.

No primeiro boot ele pede a calibração do toque (3 cruzes). Dá para refazer em Ajustes.

## Limites
- O vidro é aproximado com transparência e degradê; o LVGL não faz desfoque (blur) de verdade.
- A hora só é real com Wi-Fi (NTP, horário de Brasília). Sem Wi-Fi o relógio é de enfeite.
- Sensor de luz: não sei a polaridade na sua placa; use o botão "Inverter" se estiver ao contrário.

## GitHub Actions
O workflow `dayos-build.yml` compila automaticamente as variantes `cyd_ili9341` e `cyd_st7789` quando há alterações em `esp32cyd/` na branch `joyconxr`. Os firmwares são publicados na release `dayos-latest`.

## Créditos
LVGL (MIT), TFT_eSPI, XPT2046_Touchscreen (MIT), fonte Montserrat (SIL OFL). Personagem e ícones: originais deste projeto.
