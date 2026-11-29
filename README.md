# AG Cinema Camera — Android

## Controles implementados nesta versão
- Preview ao vivo usando CameraX.
- Gravação de vídeo MP4 com áudio, quando autorizado.
- Seleção de qualidade UHD/4K, FHD/1080p, HD/720p e SD, com fallback automático caso a câmera não suporte a opção.
- Alternância entre câmera traseira e frontal.
- Zoom por controle deslizante.
- Compensação de exposição (EV), dentro da faixa reportada pelo aparelho.
- Foco automático por toque na imagem.
- Ativação do flash/lanterna quando disponível.
- Indicador REC e moldura vermelha durante a gravação.

## Limitações importantes
Esta versão ainda NÃO oferece controle manual verdadeiro de ISO, velocidade do obturador ou balanço de branco, gravação ProRes/Blackmagic RAW, seleção de codec/bitrate/FPS, LUT .cube, zebra, false color, waveform, histograma ou monitor remoto. Não exibimos controles falsos para esses recursos. A implementação exige pipeline Camera2/CameraX e/ou processamento de imagem dedicado, além de validação no hardware real.

O suporte efetivo a resoluções e recursos depende do aparelho, das câmeras e das capacidades expostas pelo Android. O POCO X6 Pro precisa ser testado fisicamente.

## Build
O GitHub Actions compila o APK de depuração. Instale no aparelho e valide gravação, áudio, zoom, exposição, foco e troca de lentes.
