# Projeto: Controle simplificado da tomada Kateluo

**Documento de requisitos e plano de implementação**\
**Plataforma:** Android\
**Formato de entrega:** APK instalável\
**Nome provisório:** Kateluo Control\
**Versão do documento:** 1.0

------------------------------------------------------------------------

## 1. Objetivo

Desenvolver um aplicativo Android independente, extremamente simples,
para acionar uma tomada inteligente Kateluo já configurada no aplicativo
Smart Life.

O aplicativo será pensado para uso cotidiano por uma pessoa que precisa
de uma interface direta e fácil de entender. A tela principal deve
priorizar um único botão grande de acionamento e um indicador claro do
estado da tomada.

A comunicação deverá ser local pela rede Wi-Fi sempre que tecnicamente
possível, sem exigir que o usuário abra o Smart Life para cada
acionamento.

O aplicativo deverá ser distribuído como APK, permitindo instalação
manual em aparelhos Android.

## 2. Contexto e comportamento já definido

-   A tomada Kateluo já foi configurada na rede Wi-Fi pelo aplicativo
    Smart Life.
-   O Smart Life é o aplicativo utilizado atualmente para configurar e
    controlar a tomada.
-   O próprio dispositivo já possui uma configuração de desligamento
    automático após determinado período, feita no Smart Life.
-   O aplicativo novo não deverá implementar um segundo mecanismo de
    desligamento nem enviar comandos periódicos para desligar.
-   A função principal do aplicativo novo será enviar o comando
    **LIGAR**.
-   O aplicativo deverá mostrar visualmente o estado da tomada e uma
    contagem regressiva do período configurado.
-   A contagem exibida é uma representação informativa do tempo
    restante. O desligamento efetivo continua sob responsabilidade da
    configuração já existente na tomada/Smart Life.
-   A integração com uma pulseira Xiaomi Mi Band é uma etapa futura. Não
    será implementada agora, mas a arquitetura deve permitir que,
    futuramente, a pulseira envie o mesmo comando por meio do celular.

**Importante:** não presumir que o modelo da tomada oferece controle
local Tuya apenas por funcionar com Smart Life. O protocolo, a
disponibilidade de leitura do estado e os dados necessários para
autenticação local precisam ser verificados na etapa de descoberta.

## 3. Escopo da primeira versão (MVP)

### 3.1 Funcionalidades obrigatórias

1.  Conectar-se à tomada pela rede local, caso o modelo/firmware
    permita.
2.  Consultar o estado atual da tomada: ligada, desligada ou
    desconhecido/sem conexão.
3.  Enviar o comando para ligar.
4.  Exibir um botão central, grande e fácil de tocar.
5.  Exibir um indicador de estado com texto e cor:
    -   Verde: tomada ligada.
    -   Vermelho ou cinza: tomada desligada.
    -   Amarelo/cinza: estado desconhecido ou sem comunicação.
6.  Exibir uma contagem regressiva informativa, usando o tempo de
    funcionamento configurado no aplicativo.
7.  Permitir configurar esse tempo no aplicativo.
8.  Salvar as configurações localmente, para que permaneçam após fechar
    e abrir o aplicativo.
9.  Informar claramente quando não for possível confirmar o estado da
    tomada ou enviar o comando.
10. Gerar um APK de release instalável.

### 3.2 Fora do escopo da primeira versão

-   Não criar backend ou servidor próprio.
-   Não depender da nuvem Tuya para o acionamento, caso o controle local
    seja viável.
-   Não implementar login próprio.
-   Não implementar histórico detalhado de consumo elétrico.
-   Não implementar gráficos de energia.
-   Não implementar agendamentos complexos.
-   Não implementar comando de desligamento automático pelo aplicativo.
-   Não implementar integração com Mi Band nesta etapa.
-   Não modificar o firmware da tomada.

## 4. Regras de negócio

### 4.1 Acionamento

-   Ao tocar no botão principal quando a tomada estiver desligada, o
    aplicativo deve enviar o comando LIGAR.
-   O aplicativo só deve apresentar a tomada como ligada depois de
    receber confirmação confiável do dispositivo.
-   Enquanto o comando estiver sendo processado, desabilitar
    temporariamente novos toques ou indicar visualmente o processamento,
    evitando comandos duplicados.
-   Se a tomada já estiver ligada, o toque no botão não deve desligá-la.
    Na primeira versão, o comportamento deve ser **não fazer nada além
    de atualizar/consultar o estado**, evitando desligamento acidental.
-   Não enviar comando DESLIGAR na primeira versão.

### 4.2 Temporizador exibido

-   O usuário configura no aplicativo a duração que deseja visualizar,
    por exemplo, 1 minuto, 15 minutos ou 30 minutos.
-   Quando o aplicativo confirmar que a tomada passou de desligada para
    ligada por meio do próprio aplicativo, iniciar a contagem regressiva
    com a duração configurada.
-   A contagem regressiva é apenas visual; a tomada continua responsável
    por desligar conforme o temporizador que já foi configurado no Smart
    Life.
-   O tempo configurado no aplicativo deve ser mantido alinhado
    manualmente com o tempo de desligamento automático configurado no
    Smart Life, a menos que a investigação técnica descubra uma forma
    confiável de ler essa configuração do dispositivo.
-   Se o aplicativo for encerrado e aberto novamente, recuperar a
    contagem usando o horário de início/fim salvo, e não apenas um
    contador em memória.
-   Se o dispositivo for confirmado como desligado, mostrar estado
    desligado e encerrar a contagem.
-   Se o dispositivo ficar inacessível, não afirmar que está ligado ou
    desligado. Mostrar "Sem conexão"/"Estado desconhecido" e preservar a
    última informação conhecida de forma claramente identificada.
-   Se a tomada for ligada pelo botão físico, o aplicativo deverá
    detectar a mudança de estado quando consultar o dispositivo. Se
    conseguir observar a transição de desligada para ligada, poderá
    iniciar a contagem visual com a duração configurada. A detecção pode
    não ocorrer imediatamente se o aplicativo estiver fechado ou sem
    executar em segundo plano; documentar essa limitação.
-   Não prometer que a contagem visual será perfeitamente sincronizada
    com o temporizador interno da tomada até isso ser comprovado em
    testes.

### 4.3 Desligamento real

O aplicativo não deverá tentar desligar a tomada ao fim da contagem. O
desligamento real continuará sendo executado pela configuração já
existente no Smart Life/dispositivo. Se a tomada não oferecer esse
comportamento de forma independente, informar a limitação; não
substituir silenciosamente por um temporizador dependente do Android.

## 5. Interface e experiência de uso

A interface deve ser minimalista, com foco em acessibilidade e
facilidade de uso.

### Tela principal

Elementos:

1.  Nome curto do dispositivo, por exemplo, "Minha tomada".
2.  Estado atual em texto grande: "LIGADA", "DESLIGADA" ou "SEM
    CONEXÃO".
3.  Um botão circular grande no centro:
    -   Ícone de ligar/play quando desligada.
    -   Aparência verde quando ligada.
    -   Aparência neutra/vermelha quando desligada, sem sugerir que
        tocar desligará.
    -   Durante o envio do comando, mostrar carregamento.
4.  Contagem regressiva em destaque, no formato `MM:SS` ou `HH:MM:SS`.
5.  Acesso discreto às configurações do tempo.
6.  Mensagens curtas e claras em caso de erro.

Não sobrecarregar a tela com informações técnicas, endereços IP, chaves
ou dados de protocolo.

### Tela/configuração do tempo

-   Permitir definir a duração usada na contagem visual.
-   Oferecer valores rápidos (por exemplo: 1, 5, 15, 30 e 60 minutos) e,
    se simples, uma opção personalizada.
-   Explicar que o tempo deve corresponder ao desligamento automático já
    configurado no Smart Life.
-   Salvar a escolha localmente.

### Acessibilidade

-   Botão grande, com área de toque confortável.
-   Texto legível e contraste adequado.
-   Não depender apenas da cor: sempre mostrar também o texto do estado.
-   Evitar gestos complexos ou menus profundos.
-   Interface em português do Brasil.

## 6. Arquitetura técnica sugerida

A linguagem e o framework ficam a critério do implementador. Priorizar
uma solução nativa Android, simples de manter e que gere APK.

**Sugestão preferencial:** - Kotlin. - Android Studio / Gradle. -
Jetpack Compose para interface. - Coroutines para operações
assíncronas. - DataStore para configurações e estado mínimo
persistido. - Uma arquitetura simples MVVM, sem camadas desnecessárias.

Java com layouts tradicionais também é aceitável se houver justificativa
técnica. Não utilizar React Native, Flutter ou outra camada
multiplataforma sem uma vantagem concreta para este projeto.

### Separação de responsabilidades

Criar uma interface de domínio para a tomada, por exemplo:

-   `SmartPlugRepository`
    -   `getStatus()`
    -   `turnOn()`
    -   `observeStatus()` ou mecanismo equivalente de atualização
-   `PlugConnection`
    -   descoberta/identificação do dispositivo
    -   conexão e comunicação
-   `TimerRepository` ou componente equivalente
    -   salvar duração configurada
    -   salvar instante de início/fim
    -   calcular tempo restante
-   `SettingsRepository`
    -   persistir configurações

A interface principal não deve conhecer detalhes do protocolo Tuya. Isso
permitirá substituir a implementação de comunicação se a descoberta
mostrar outro protocolo.

## 7. Descoberta técnica e comunicação com a tomada

Esta é a principal incerteza do projeto e deve ser resolvida antes de
implementar a interface de comunicação definitiva.

### 7.1 Investigar o dispositivo

1.  Confirmar o modelo exato e, se possível, o identificador do
    dispositivo no Smart Life.
2.  Verificar se a tomada é realmente baseada em Tuya e qual
    protocolo/firmware utiliza.
3.  Identificar se o dispositivo permite comunicação local na rede
    Wi-Fi.
4.  Verificar como obter de forma legítima e segura os dados necessários
    para autenticação local, como Device ID, Local Key, versão do
    protocolo e IP, se aplicável.
5.  Não solicitar que o usuário publique chaves ou credenciais secretas.
    Não gravar segredos em logs.
6.  Não presumir que o endereço IP é fixo; prever descoberta ou
    configuração/reserva DHCP, conforme o protocolo permitir.

### 7.2 Prova de conceito antes do app

Antes de integrar o protocolo ao Android:

1.  Usar uma ferramenta de diagnóstico conhecida, como TinyTuya, somente
    se a tomada for confirmada como compatível.
2.  Consultar o estado atual.
3.  Ligar a tomada por comando local.
4.  Acionar o botão físico e verificar se o estado reportado muda.
5.  Desligar pelo botão físico e verificar novamente.
6.  Verificar quais dados de estado e energia são efetivamente
    disponibilizados.
7.  Documentar versão do protocolo, pontos de dados (DPs) relevantes e
    limitações encontradas.

Não incluir valores inventados de DP, chaves, portas ou versão de
protocolo. Não copiar exemplos de outro modelo sem validação.

### 7.3 Implementação local no Android

Depois da prova de conceito:

1.  Implementar somente os comandos e consultas realmente confirmados.
2.  Usar bibliotecas mantidas e compatíveis com Android, ou implementar
    o protocolo documentado se necessário.
3.  Executar operações de rede fora da thread principal.
4.  Tratar timeout, desconexão, resposta inválida e dispositivo
    indisponível.
5.  Evitar polling excessivamente frequente; escolher intervalo razoável
    e permitir atualização manual/ao abrir o app.
6.  Não manter serviço em segundo plano continuamente na primeira versão
    sem necessidade comprovada.
7.  Respeitar as permissões e restrições de rede da versão Android
    escolhida.
8.  Não incluir Local Key ou outros segredos diretamente no código-fonte
    versionado. Explicar as opções de armazenamento seguro no
    dispositivo.

### 7.4 Alternativa se o controle local não for possível

Se o firmware não permitir controle local ou se os dados necessários não
puderem ser obtidos de forma segura, não simular que o controle local
funciona.

Apresentar um relatório curto com: - O que foi testado. - O que o
dispositivo permite. - Qual requisito bloqueou a comunicação local. -
Alternativas viáveis, como integração oficial Tuya/Smart Life via nuvem,
deixando claro que isso muda o requisito de operação local e pode exigir
conta, configuração e credenciais de desenvolvedor.

Não implementar a alternativa em nuvem sem aprovação explícita do
usuário.

## 8. Atualização do estado

O aplicativo precisa diferenciar três estados:

-   `ON`: confirmação de que a tomada está ligada.
-   `OFF`: confirmação de que a tomada está desligada.
-   `UNKNOWN`/`UNAVAILABLE`: não foi possível consultar o dispositivo.

Atualizar o estado: - Ao abrir o aplicativo. - Depois de enviar o
comando LIGAR. - Periodicamente enquanto a tela estiver aberta, em
intervalo moderado. - Ao retornar ao primeiro plano.

A leitura do estado deve refletir também mudanças feitas pelo botão
físico, desde que o protocolo disponibilize essa informação.

Não mostrar "ligada" apenas porque o comando foi enviado. A confirmação
deve vir de resposta do dispositivo ou consulta posterior bem-sucedida.

## 9. Segurança e confiabilidade

-   Não enviar comandos para IPs arbitrários recebidos de fontes não
    confiáveis.
-   Validar respostas e tratar falhas de rede.
-   Não registrar Local Key, tokens ou credenciais.
-   Guardar dados sensíveis usando mecanismos seguros do Android, se
    forem necessários.
-   Não solicitar permissões que não sejam necessárias.
-   Exibir claramente quando o celular não estiver na mesma rede local
    da tomada.
-   Não afirmar que o comando foi executado quando não houver
    confirmação.
-   Considerar que a tomada pode estar desligada da energia ou
    desconectada do Wi-Fi.

## 10. Compatibilidade e instalação por APK

A entrega precisa permitir instalação manual em Android.

Requisitos: 1. Definir `minSdk` compatível com uma faixa razoável de
aparelhos Android atuais, justificando a escolha. 2. Configurar
`applicationId`, nome e ícone do aplicativo. 3. Gerar APK de debug para
testes. 4. Gerar APK de release assinado para instalação normal. 5.
Fornecer instruções simples para instalar o APK no celular. 6.
Documentar como atualizar versões futuras mantendo a mesma assinatura.
7. Não entregar somente um projeto que dependa da Play Store. 8. Não
incluir chaves de assinatura privadas no repositório ou no APK. 9.
Fornecer o caminho exato do APK gerado e os comandos Gradle para
reproduzir a compilação.

A instalação poderá exigir que o usuário autorize "instalar apps
desconhecidos" para o aplicativo usado na instalação do APK, conforme a
versão do Android.

## 11. Preparação para integração futura com Mi Band

Não desenvolver esta parte agora. Apenas evitar decisões que impeçam sua
implementação.

No futuro, a pulseira deverá: 1. Exibir uma ação simples de ligar a
tomada. 2. Enviar a ação ao celular por Bluetooth ou pelo mecanismo de
integração suportado pelo modelo e pelo aplicativo de pulseira. 3. Fazer
o aplicativo Android receber essa ação. 4. Reutilizar exatamente o mesmo
caso de uso `turnOn()` já utilizado pelo botão da tela principal.

Requisitos de arquitetura: - Manter a lógica de acionamento independente
da interface. - Expor um caso de uso/serviço interno reutilizável para
diferentes origens de comando. - Não acoplar a lógica da tomada
diretamente aos componentes visuais. - Documentar que a compatibilidade
dependerá do modelo exato da Mi Band e do método de instalação de apps
disponível nela.

A pulseira não deverá se comunicar diretamente com a tomada nesta
arquitetura inicial; o celular será o intermediário.

## 12. Plano de execução passo a passo

### Fase 1 --- Inspeção e viabilidade

1.  Examinar as informações disponíveis sobre a tomada e o Smart Life.
2.  Confirmar modelo e protocolo.
3.  Verificar controle e leitura de estado pela rede local.
4.  Testar acionamento e botão físico.
5.  Entregar um relatório de viabilidade antes de assumir que o
    protocolo funciona.

**Critério de aceite:** prova de conceito consegue ler o estado e enviar
LIGAR localmente, ou documenta objetivamente por que isso não foi
possível.

### Fase 2 --- Projeto Android básico

1.  Criar projeto Android.
2.  Configurar idioma, tema e identidade visual simples.
3.  Criar tela principal com estados `ON`, `OFF` e `UNKNOWN`.
4.  Criar tela/controle de duração.
5.  Persistir as configurações.
6.  Implementar dados simulados apenas para desenvolver a interface,
    claramente separados da implementação real.

**Critério de aceite:** interface funciona e deixa claro que dados
simulados não representam a tomada real.

### Fase 3 --- Integração real

1.  Implementar a comunicação local validada.
2.  Implementar consulta do estado.
3.  Implementar comando LIGAR.
4.  Implementar atualização após comando.
5.  Implementar detecção de mudanças feitas pelo botão físico enquanto o
    app estiver ativo.
6.  Tratar perda de conexão e erros.

**Critério de aceite:** ligar pelo aplicativo e observar mudanças de
estado reais, inclusive acionamento físico, quando suportado.

### Fase 4 --- Contagem regressiva

1.  Permitir configurar a duração visual.
2.  Iniciar a contagem após confirmação de estado ligado e evento de
    acionamento conhecido.
3.  Salvar instante de início/fim para recuperar a contagem após reabrir
    o app.
4.  Encerrar a contagem quando houver confirmação de estado desligado.
5.  Tratar reinício do celular e falta de observação da transição sem
    inventar tempo restante.

**Critério de aceite:** contagem é consistente e suas limitações ficam
claras; o desligamento real continua sob responsabilidade da tomada.

### Fase 5 --- Testes e APK

1.  Testar celular e tomada na mesma rede.
2.  Testar tomada desligada/ligada pelo botão físico.
3.  Testar perda e retorno do Wi-Fi.
4.  Testar comando duplicado e toques repetidos.
5.  Testar encerramento/reabertura do aplicativo.
6.  Testar instalação limpa do APK.
7.  Gerar APK release assinado e instruções.

**Critério de aceite:** APK instala e executa em aparelho Android
compatível, com os cenários essenciais documentados.

### Fase 6 --- Documentação e preparação futura

1.  Criar README com requisitos e configuração.
2.  Documentar protocolo e limitações sem expor segredos.
3.  Documentar compilação e instalação do APK.
4.  Registrar pontos de extensão para futura integração Mi Band.

## 13. Testes de aceitação

-   [ ] O APK instala manualmente em um Android compatível.
-   [ ] A tela principal é simples e está em português.
-   [ ] O estado é exibido como ligado, desligado ou sem conexão.
-   [ ] O botão envia apenas LIGAR quando a tomada está desligada.
-   [ ] Tocar quando já está ligada não envia DESLIGAR.
-   [ ] O app não afirma sucesso sem confirmação.
-   [ ] O estado muda quando a tomada é acionada fisicamente, se o
    protocolo permitir e o app estiver consultando.
-   [ ] A contagem visual usa a duração configurada.
-   [ ] O app deixa claro que o desligamento é responsabilidade da
    configuração da tomada no Smart Life.
-   [ ] A contagem não é apresentada como sincronizada com o timer
    interno sem confirmação técnica.
-   [ ] Falhas de conexão são tratadas com mensagem clara.
-   [ ] Não há segredos nos logs ou no código versionado.
-   [ ] Existe APK de release assinado e instrução de instalação.
-   [ ] A arquitetura permite adicionar uma origem de comando Mi Band no
    futuro sem reescrever a lógica de acionamento.

## 14. Entregáveis esperados

1.  Código-fonte completo do projeto Android.
2.  Relatório da descoberta técnica e da prova de conceito.
3.  Aplicativo funcional com interface minimalista.
4.  APK de debug.
5.  APK de release assinado, com instruções para assinatura/geração
    reproduzível.
6.  README com instalação, configuração, limitações e compilação.
7.  Testes essenciais e seus resultados.
8.  Documentação breve explicando como a futura integração Mi Band
    poderá reutilizar a função de acionamento.

## 15. Instruções importantes para o agente de desenvolvimento

-   Trabalhe em etapas e valide cada fase antes de avançar.
-   Não invente capacidades do dispositivo, protocolo, pontos de dados,
    chaves ou resultados de testes.
-   Não comece pela implementação definitiva do protocolo antes da prova
    de conceito.
-   Não substitua controle local por nuvem sem autorização.
-   Não implemente desligamento pelo aplicativo na primeira versão.
-   Não transforme o projeto em um sistema complexo com backend
    desnecessário.
-   Priorize segurança, simplicidade e clareza para o usuário final.
-   Ao final de cada fase, informe arquivos criados/alterados, testes
    executados, resultados e pendências.
-   Se faltar uma informação indispensável, faça uma pergunta objetiva
    em vez de presumir.

------------------------------------------------------------------------

# Prompt para executar o projeto no Claude Code

Use o prompt abaixo na raiz da pasta onde deseja criar o projeto:

> Leia integralmente o arquivo `KATELUO_CONTROL.md` e trate-o como a
> especificação principal do projeto.
>
> Quero que você desenvolva o aplicativo Android descrito nessa
> documentação. O objetivo é entregar um APK instalável manualmente, com
> uma interface extremamente simples para acionar minha tomada
> inteligente Kateluo, atualmente configurada pelo Smart Life.
>
> **Siga obrigatoriamente esta ordem:**
>
> 1.  Analise a especificação e apresente um plano técnico curto.
> 2.  Comece pela fase de descoberta: confirme o modelo/protocolo e
>     investigue se é possível consultar o estado e enviar o comando
>     LIGAR diretamente pela rede local.
> 3.  Faça uma prova de conceito antes de implementar a comunicação
>     definitiva no Android. Se necessário, explique quais dados
>     técnicos preciso fornecer e como obtê-los com segurança. Nunca
>     peça que eu publique Local Key, tokens ou senhas.
> 4.  Não presuma que compatibilidade com Smart Life garante protocolo
>     Tuya local. Não invente Device ID, Local Key, versão, IP, porta ou
>     DP.
> 5.  Se o controle local for viável, implemente o aplicativo Android
>     nativo, preferencialmente com Kotlin e Jetpack Compose, seguindo a
>     documentação.
> 6.  Se não for viável, pare antes de trocar para uma solução em nuvem
>     e apresente as alternativas para minha aprovação.
> 7.  Implemente somente o comando LIGAR na primeira versão. Se a tomada
>     já estiver ligada, não faça nada que possa desligá-la.
> 8.  A tomada é responsável pelo desligamento automático, pois essa
>     configuração já existe no Smart Life. O app deve apenas mostrar
>     uma contagem regressiva informativa e não deve enviar comando
>     DESLIGAR ao fim dela.
> 9.  Prepare a arquitetura para que uma futura Mi Band possa acionar o
>     mesmo caso de uso por intermédio do celular. Não implemente a
>     integração com a pulseira agora.
> 10. Teste o projeto, gere APK de debug e APK de release assinado de
>     forma reproduzível e documente como instalar no Android.
>
> Priorize uma solução simples, confiável, segura e fácil de manter. Não
> adicione backend, servidor ou funcionalidades fora do escopo sem
> necessidade e sem minha aprovação.
>
> Trabalhe por fases. Antes de avançar para uma fase que dependa de
> dados ou decisões minhas, explique exatamente o que precisa e aguarde
> minha resposta. Ao concluir cada fase, mostre o que foi feito, os
> testes e o que falta.
>
> Comece lendo a documentação e executando apenas a análise e a primeira
> etapa de descoberta técnica. Não gere uma implementação fictícia para
> fingir que a tomada já está integrada.
