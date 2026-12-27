# Arquitetura técnica

## Objetivo

Descobrir dispositivos Bluetooth próximos, mostrar informações disponíveis ao aplicativo Android e permitir que o usuário mantenha uma lista local de equipamentos prioritários.

## Fluxo de descoberta

- Bluetooth Classic: `BluetoothAdapter.startDiscovery()` e eventos `ACTION_FOUND`.
- BLE: `BluetoothLeScanner.startScan()` e resultados `ScanCallback`.
- Dispositivos pareados: `BluetoothAdapter.bondedDevices`.
- Identidade local: endereço Bluetooth disponibilizado pelo Android.
- Proximidade aproximada: RSSI, sem conversão fixa para metros.

## Prioridade

A prioridade é uma preferência do aplicativo, armazenada localmente. Ela ordena a lista e destaca os dispositivos escolhidos. Não altera a política de conexão do acessório nem concede controle sobre sessões de outros celulares.

## Pareamento e conexão

O pareamento é solicitado por `BluetoothDevice.createBond()`, que inicia o procedimento padrão do Android. A conexão de áudio Bluetooth Classic (A2DP) é gerenciada pelo sistema e pelo acessório; não existe uma API pública genérica para assumir uma sessão A2DP ativa ou desconectar remotamente outro telefone.

Futuras integrações de troca devem usar somente APIs públicas/documentadas do fabricante ou fluxos que exijam autorização no próprio equipamento.

## Segurança e privacidade

- Sem interferência de RF.
- Sem tentativa de derrubar conexões de terceiros.
- Sem envio de comandos proprietários não documentados.
- Os favoritos são armazenados apenas no dispositivo.
- Permissões são solicitadas no momento de uso.

## Próximos componentes

- Repository para abstrair descoberta e persistência.
- Room para histórico e cadastro.
- Telas de detalhes e preferências.
- Testes unitários para classificação e ordenação.
