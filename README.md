# Energia Portão

Aplicativo Android com um botão para **ligar a tomada inteligente que alimenta o motor do portão**.

O motor fica sem energia no dia a dia. O app libera a energia por um tempo, e o portão continua
sendo aberto e fechado pelo controle remoto de sempre. Depois, a tomada desliga sozinha.

[![Baixar APK](https://img.shields.io/badge/Baixar_APK-Android_8.0%2B-12633A?style=for-the-badge&logo=android&logoColor=white)](https://github.com/GustavoMacrini/Energia-Portao/raw/main/apk/energia-portao.apk)

![Telas do app: tomada desligada, tomada ligada com contagem regressiva e tela de conexão](docs/telas.png)

*Telas da versão de demonstração, com uma tomada simulada.*

- Funciona no Wi-Fi de casa, em outro Wi-Fi ou por dados móveis.
- Não precisa de servidor próprio nem de computador ligado.
- Mostra se a tomada está ligada, desligada ou sem conexão, e o tempo restante aproximado.
- Não tem comando de desligar: quem desliga é a tomada, pelo tempo definido no Smart Life.

## Tomada utilizada

| | |
|---|---|
| Marca | **Kateluo** |
| Tipo | Tomada inteligente Wi-Fi com medição de consumo |
| Produto, segundo a Tuya | Smart plug+ |
| Modelo, segundo a Tuya | **LN CB2S** |
| Product ID | `jyevt35asegsjj1n` |
| Aplicativo de fábrica | Smart Life (plataforma Tuya) |
| Protocolo local | Tuya 3.5 |

O modelo comercial da embalagem não foi identificado. Outras tomadas Tuya podem funcionar, mas só
esta foi testada. O app depende dos pontos de dados `switch_1` (ligar) e, para ler o tempo de
desligamento, `switch_inching`.

> **Atenção:** confira se a corrente máxima na etiqueta da tomada suporta o motor, que puxa mais
> corrente na partida. Na dúvida, consulte um eletricista.

## Configuração

### 1. Prepare a tomada no Smart Life

1. Conecte a tomada ao Wi-Fi pelo app **Smart Life**, com uma conta registrada (não use conta de
   convidado).
2. Configure o tempo de energia, como explicado a seguir.

#### Quanto tempo a energia fica ligada (Inching)

Esse tempo é configurado **no Smart Life**, e não neste app. A função se chama **Inching**: é o
tempo que a tomada fica ligada depois de receber **qualquer sinal para ligar**, seja deste app, do
Smart Life ou do botão físico. Quando o tempo acaba, a tomada desliga sozinha.

1. No Smart Life, abra a tomada e toque em **Timer**.
2. Na barra de cima, escolha a aba **Inching**. Se ela não aparecer, deslize a barra para o lado.
3. Ative a chave e escolha os minutos e os segundos.

![Smart Life: tela da tomada com o botão Timer e aba Inching ativada com 5 minutos](docs/smartlife-inching.png)

No exemplo, a energia fica ligada por 5 minutos a cada acionamento. Escolha um tempo suficiente para
o portão completar o movimento, com folga: se acabar antes, o motor fica sem energia no meio do
caminho.

O Energia Portão lê esse tempo da tomada e o usa na contagem regressiva, sem ajuste no app. Se o
Inching estiver desativado, a tomada **não desliga sozinha**, e o app mostra um aviso.

### 2. Obtenha as credenciais no site da Tuya

O app usa a API oficial da Tuya, que exige um projeto gratuito de desenvolvedor. Os nomes dos menus
podem variar um pouco.

**Criar o projeto**

1. Entre em **[platform.tuya.com](https://platform.tuya.com)** e crie uma conta. O endereço antigo,
   `iot.tuya.com`, pode não abrir.
2. No menu lateral, abra **Cloud > Project Management** (ou **Development**) e clique em
   **Create Cloud Project**.
3. Preencha:

   | Campo | Valor |
   |---|---|
   | Project Name | qualquer nome, por exemplo `portao` |
   | Industry | Smart Home |
   | Development Method | Smart Home |
   | Data Center | **Western America Data Center** (funcionou com uma conta do Brasil) |

4. Em **Service API**, confirme que **IoT Core** e **Authorization** estão na lista. Se faltar
   algum, adicione-o.

**Vincular a tomada ao projeto**

5. No projeto, abra **Devices > Link Tuya App Account > Add App Account**. Aparece um QR code.
6. No celular, abra o Smart Life, vá à aba **Eu** e use o leitor de QR code para autorizar.
7. Escolha o vínculo **Automatic**. Se o site perguntar a permissão, escolha a que permite
   **controlar** os aparelhos: com acesso só de leitura, o comando de ligar pode ser recusado.
8. Confira se a tomada aparece na lista de aparelhos. Se não aparecer, o data center
   provavelmente é outro: troque-o e repita o vínculo.

**Copiar os códigos**

9. Na aba **Overview** do projeto, em **Authorization Key**, estão os dois códigos que o app pede:
   - **Access ID/Client ID**
   - **Access Secret/Client Secret** (clique no olho para mostrar)

> **Não publique esses códigos** nem envie prints deles. Quem os tiver poderá controlar os
> aparelhos vinculados ao projeto. Se vazarem, gere um novo Secret ou exclua o projeto.

### 3. Instale o app

1. No celular, toque em **Baixar APK**, no começo desta página.
2. Abra o arquivo. Se o Android pedir, autorize "instalar apps desconhecidos" para o navegador.
3. Abra o **Energia Portão**, cole o **Access ID** e o **Access Secret**, escolha o data center do
   projeto e toque em **Conectar**. O app encontra a tomada sozinho.

Os códigos ficam cifrados no celular e não entram no backup.

### 4. Opcional: uso em casa sem internet

Em **Ajustes > Rede de casa**, informe o IP da tomada, por exemplo `192.168.0.50`. Ele aparece na
lista de aparelhos conectados do roteador. Reserve esse IP no roteador (reserva DHCP) para ele não
mudar. Quando o Wi-Fi alcança a tomada, o app fala direto com ela; senão, usa a internet.

### 5. Renove o plano gratuito

O teste gratuito do **IoT Core** tem prazo. Quando ele vence, o acesso pela internet para, e o app
avisa. Para renovar, abra o IoT Core em platform.tuya.com e peça a extensão (**Extend Trial
Period**). O Smart Life e o uso pela rede de casa não dependem dessa renovação.

## Problemas comuns

| Mensagem ou situação | O que fazer |
|---|---|
| A Tuya recusou o acesso | Confira os dois códigos, o data center e as permissões do projeto |
| Nenhuma tomada neste projeto | Refaça o vínculo com o Smart Life e confira o data center |
| O acesso pela internet venceu | Renove o IoT Core (passo 5) |
| A tomada está sem energia ou sem Wi-Fi | Verifique a tomada e o roteador |
| A energia acaba cedo ou tarde demais | Ajuste o tempo no Smart Life, em **Timer > Inching** |
| O app avisa que o desligamento automático está desativado | Ative o **Inching** no Smart Life |
| A tomada foi pareada de novo | Em **Ajustes**, toque em **Refazer conexão** |
| Tempo restante desconhecido | A tomada foi ligada com o app fechado; a próxima vez será contada |

## Limitações

- A contagem é aproximada: começa no envio do comando e não lê o relógio interno da tomada.
- O botão físico da tomada só é percebido com o app aberto.
- O app nunca reenvia o comando sozinho. Um reenvio atrasado poderia energizar o motor fora de hora.

---

## Para desenvolvedores

Kotlin, Jetpack Compose e nenhuma biblioteca de terceiros para falar com a Tuya.

| Pasta | Conteúdo |
|---|---|
| `domain/` | regras, sem Android nem Tuya: `SmartPlug`, `RoutedPlug`, `PlugController`, contagem |
| `tuya/` | protocolo local 3.5 e API da nuvem |
| `data/` | configuração cifrada, contagem salva, rede Wi-Fi |
| `ui/` | telas |
| `src/demo/` | tomada **simulada**, só para testar as telas |
| `descoberta/` | scripts em Python usados para investigar o protocolo |

### Compilar

Requer o Android Studio, com o SDK 35. No PowerShell, na raiz do projeto:

```powershell
powershell -ExecutionPolicy Bypass -File ferramentas\criar-chave.ps1   # só na primeira vez
powershell -ExecutionPolicy Bypass -File ferramentas\gerar-apks.ps1    # testa e gera os APKs em apk\
```

Os arquivos intermediários ficam em `%LOCALAPPDATA%\KateluoControl-build`.

Para lançar uma atualização, aumente `versionCode` e `versionName` em `app/build.gradle.kts`. Use
sempre a mesma chave, guardada em `%USERPROFILE%\.kateluo-control`: sem ela, o Android não aceita
instalar por cima. Nunca coloque essa pasta no repositório.

### Pontos de dados usados

| DP | Código | Uso |
|---|---|---|
| 1 | `switch_1` | liga e informa o estado |
| 43 | `switch_inching` | Inching: 1 byte de ativação + 2 bytes com os segundos, em Base64 |

Formato do DP 43 confirmado na tomada com dois valores: `AQAF` (5 s) e `AQEs` (5 min).

### Futura Mi Band

Não implementada. O ponto de entrada é `KateluoApp.controller.turnOn()`, o mesmo do botão. Ele não
depende da tela e já trata toque repetido e falta de confirmação. Faltaria um componente Android
que receba a ação da pulseira e o chame. A viabilidade depende do modelo da pulseira.

### Testes

| Teste | Resultado |
|---|---|
| 31 testes automatizados (regras, protocolo, nuvem) | passaram |
| Código do app, no PC, com a tomada real, pela rede local e pela nuvem | passou |
| Tomada desliga sozinha após o comando, nas duas rotas | passou |
| Telas e contagem após reabrir, no emulador Android 15 com tomada simulada | passou |
| Celular físico com a tomada real, botão físico, Wi-Fi sem internet, Android 8 a 14 | **pendente** |

`RealPlugTest` exercita a tomada real e fica desativado por padrão; as instruções estão no arquivo.
