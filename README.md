# Bluetooth Control

Aplicativo Android para descoberta, classificação e gerenciamento de dispositivos Bluetooth.

## Estado do projeto

Primeira base Android: estrutura Gradle, interface Compose e descoberta de dispositivos próximos.

## Funcionalidades planejadas

- Descoberta BLE e dispositivos clássicos encontrados pelo Android.
- Exibição de dispositivos pareados.
- Classificação básica por classe Bluetooth e serviços anunciados.
- Favoritos e prioridades locais.
- Solicitação de pareamento/conexão quando suportada pelo Android e pelo dispositivo.
- Registro local de operações.

## Limites técnicos

O Android não oferece a aplicativos comuns uma API universal para desconectar um terceiro de uma caixa de som ou assumir uma conexão A2DP ativa. O app não interfere em radiofrequência nem tenta interromper conexões de terceiros. A troca depende dos recursos do acessório, do pareamento autorizado e dos mecanismos de conexão disponibilizados pelo sistema.

A intensidade RSSI é uma indicação aproximada de proximidade, não uma medição confiável em metros.

## Requisitos

- Android Studio recente
- JDK 17
- Android SDK 35

## Compilar

Abra o projeto no Android Studio e execute a configuração Gradle. Para gerar o APK debug:

```bash
gradle assembleDebug
```

O APK ficará em `app/build/outputs/apk/debug/app-debug.apk`.

## CI

O workflow GitHub Actions compila o APK debug a cada push e disponibiliza o artefato na execução.
