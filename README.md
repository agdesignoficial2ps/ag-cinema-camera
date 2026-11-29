# AG Cinema Camera — Android starter (v0.1.0)

Este é o primeiro esqueleto funcional do projeto Android, preparado para abrir no Android Studio.

## O que já está implementado
- Preview da câmera traseira com CameraX.
- Seleção automática da maior qualidade de vídeo que o CameraX reportar (UHD, FHD, HD, SD).
- Gravação MP4 na pasta `Movies/AG Cinema Camera`.
- Áudio durante a gravação, após permissão.
- Moldura vermelha durante a gravação.
- Interface inicial em paisagem.

## Como abrir
1. Extraia o ZIP.
2. Abra a pasta `AG_Cinema_Camera_Android` no Android Studio.
3. Aguarde a sincronização do Gradle.
4. Conecte o POCO X6 Pro 5G com depuração USB ativada.
5. Execute o app pelo Android Studio.

## Limitações desta primeira base
Este ZIP é código-fonte de partida, não um APK compilado. A compilação precisa ser feita no Android Studio com o Android SDK instalado. Ainda não foram implementados LUTs `.cube`, controles manuais ISO/shutter/WB/foco, zebras, false color, waveform, histograma ou transmissão remota. Esses recursos exigem implementação e testes específicos; a disponibilidade de cada controle depende das capacidades Camera2 expostas pelo aparelho e do pipeline de vídeo.

## Próximas etapas técnicas
1. Consultar Camera2 CameraCharacteristics no POCO e listar controles/formatos suportados.
2. Implementar controles manuais reais e interface de exposição/foco/WB.
3. Criar pipeline GPU para LUT `.cube` aplicada antes da codificação.
4. Implementar zebras, false color, histograma e waveform.
5. Criar monitor remoto: WebRTC para redes diferentes e modo LAN/Wi-Fi local.
6. Testar estabilidade, temperatura, bitrate, áudio e duração de gravação no aparelho.
