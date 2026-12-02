# Direção Segura (Etapa 1: gravação em loop + serviço)

## Gerar o APK sem computador
1. Crie um repositório no GitHub e envie todos estes arquivos (mantenha a pasta .github).
2. Aba Actions > "Build APK" > aguarde ficar verde.
3. Abra a execução > Artifacts > DirecaoSegura-debug-apk > baixe e instale.

Vídeos ficam em: Android/data/br.com.direcaosegura/files/Movies/DirecaoSegura/AAAA-MM-DD/
Arquivos com "PROTEGIDO" no nome nunca são apagados pelo limite de espaço.

## Etapa 2 (v0.2.0)
- Aba Alertas: impacto, frenagem brusca, aceleração brusca e excesso de velocidade, com totais de viagens, tempo e distância.
- Impacto protege o trecho de vídeo atual e o seguinte (renomeia com _PROTEGIDO).
- Pedido para liberar a bateria na primeira gravação.
- Configurações: sensibilidade, limite de velocidade e teste de câmeras simultâneas.

## Etapa 3 (v0.3.0)
- Aba Pontuação: nota de 0 a 100 dos últimos 30 dias (mostra 0 até somar 5 km), anel de progresso, gráfico dos últimos 7 dias, dica e conquistas.
- Cálculo: pontos perdidos por 100 km rodados, com peso por alerta (impacto 15, frenagem 4, aceleração 3, velocidade 3).

## Etapa 4 (v0.4.0): backup no Google Drive
O APK agora é assinado com a chave fixa app/direcaosegura.jks (para o SHA-1 não mudar a cada build).
MANTENHA O REPOSITÓRIO PRIVADO: a senha da chave está no build.gradle.kts.

Configuração no Google Cloud Console (gratuito):
1. Crie um projeto e ative a "Google Drive API".
2. Tela de consentimento OAuth: tipo Externo, em modo de teste, e adicione seu e-mail em "Usuários de teste".
3. Credenciais > Criar credenciais > ID do cliente OAuth > Android.
   Nome do pacote: br.com.direcaosegura
   Impressão digital SHA-1: veja SHA1.txt
4. Instale o app, abra Perfil > Entrar com Google > ative "Enviar vídeos ao Drive".
Os vídeos vão para a pasta DirecaoSegura/AAAA-MM-DD no seu Drive (o app só enxerga o que ele mesmo criou).

## v0.5.0
- Aba Alertas: toque em um alerta para assistir ao trecho de vídeo (começa 10 s antes) e abrir o local no mapa.

## v0.6.0
- Os arquivos eventos.jsonl e viagens.jsonl também vão para a pasta DirecaoSegura do Drive (alimentam o painel web).
- Painel web: veja a pasta "painel" (index.html + LEIA-ME.txt), que vai em um repositório público separado.

## v0.7.0
- Escolha de câmera na tela de gravação: Traseira, Frontal ou Duas (ao mesmo tempo, se o aparelho permitir; senão volta para a traseira e avisa).
- Arquivos das duas câmeras: DS_data_hora_T.mp4 (traseira) e DS_data_hora_F.mp4 (frontal).
- Cronômetro mostra os MB gravados; mensagens de erro de gravação com o motivo.
- Perfil > Meus vídeos gravados: lista, reproduz e salva na Galeria (Movies/DirecaoSegura).

## v0.8.0
- Tela "Meus vídeos": agrupa traseira e frontal do mesmo momento; botão "Ver as duas juntas" toca as duas ao mesmo tempo.
- Botão "Vídeos" na tela de gravação.
- Mensagem de login do Google com código do erro.

## v0.9.0 - Redesenho (etapa 1)
- Visual novo, escuro: Início (botão grande de proteção + cartões), Câmera, Histórico (Alertas, Vídeos, Pontuação) e Ajustes.
- Ajustes: contato de emergência, palavra secreta, modo, retenção no Drive, gravação e Drive. Contato, palavra, modo e retenção ainda só são guardados (entram em ação nas próximas etapas).
- Temperatura do aparelho no Início.

## v0.10.0 - Palavra-chave e SMS
- Com a proteção ligada, o app escuta a palavra secreta (offline, modelo de voz baixado uma vez em Ajustes) e, a cada vez que ela é falada, envia um SMS em silêncio aos contatos (até 3), com data, hora e localização.
- Mensagem editável, com botão "Restaurar padrão" e "Enviar SMS de teste".
- O evento aparece em Histórico > Alertas e o trecho de vídeo é protegido.

## v0.11.0 - Para qualquer aparelho
- Qualidade "Auto" (720p em celular simples, 1080p nos demais) e limite de espaço "Auto" (30% do espaço livre).
- Botões de câmera só aparecem se o aparelho tiver a câmera (frontal / duas ao mesmo tempo).
- Sensor de impacto funciona também em aparelhos sem acelerômetro linear; galeria funciona em Android 8 e 9.
- "Primeiros passos" no Início guia a configuração e some quando tudo estiver pronto.
- Assinatura de publicação por segredos do GitHub e guia PUBLICAR.md.

## v0.12.0
- Novo nome: Direção Segura (pacote br.com.direcaosegura).
- Qualidade 480p.
- Avisos permitidos pela Play Store: e-mail automático pelo Google Drive e WhatsApp/SMS com um toque; permissões de SMS e de bateria restritas foram removidas.
- Política de privacidade e termos de uso em painel/ (modelos para preencher).
