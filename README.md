# Bluetooth Control

Aplicativo Android para descoberta, classificação e gerenciamento local de dispositivos Bluetooth.

## Primeira versão — 0.1.0

Implementado nesta etapa:

- Descoberta de dispositivos Bluetooth Classic pelo mecanismo de discovery do Android.
- Varredura Bluetooth Low Energy (BLE).
- Listagem dos dispositivos já pareados.
- Exibição de nome, endereço, tipo, categoria aproximada e RSSI.
- Lista local de dispositivos prioritários, persistida em SharedPreferences.
- Solicitação de pareamento pelo fluxo padrão do Android.
- GitHub Actions para compilar e publicar o APK debug como artefato da execução.

## Limites técnicos importantes

A prioridade configurada no aplicativo organiza a lista e identifica os dispositivos preferidos. Ela não concede privilégio sobre o rádio Bluetooth nem permite assumir uma sessão de áudio ocupada.

Aplicativos Android comuns não têm uma API pública universal para desconectar um celular de uma caixa de som, controlar remotamente o perfil A2DP de qualquer fabricante ou forçar a troca de titularidade. Uma troca só poderá ser automatizada quando o acessório oferecer um mecanismo documentado e autorizado para isso. O projeto não interfere em radiofrequência nem interrompe conexões de terceiros.

RSSI é uma indicação de intensidade de sinal e não uma medição precisa de distância. Paredes, obstáculos, antenas e interferência alteram o valor.

A descoberta Classic/BLE também não revela todos os dispositivos: aparelhos ocultos, não descobríveis ou que não anunciam BLE podem não aparecer.

## Requisitos

- Android Studio recente
- JDK 17
- Android SDK 35
- Gradle 8.9 (usado pelo CI)

## Compilar localmente

Abra o repositório no Android Studio e sincronize o Gradle. Para gerar o APK debug:

```bash
gradle assembleDebug
```

O APK ficará em `app/build/outputs/apk/debug/app-debug.apk`.

## GitHub Actions

O workflow `.github/workflows/android.yml` compila em pushes na branch `main`, pull requests e execução manual. O APK debug é publicado como artefato do workflow.

## Próximas etapas

1. Melhorar filtros e classificação dos dispositivos.
2. Adicionar armazenamento Room e histórico.
3. Adicionar detalhes do dispositivo e fluxo guiado de conexão/pareamento.
4. Investigar integrações específicas de fabricantes para troca autorizada de conexão.
5. Testar em aparelhos Android reais e ajustar permissões por versão.
