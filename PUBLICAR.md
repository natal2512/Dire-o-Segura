# Guia para vender o Direção Segura

## 1. Chave de assinatura própria (obrigatório)
A chave que vem no projeto (app/direcaosegura.jks) é só para testes e a senha está no código. Para vender:
1. No computador, gere sua chave e GUARDE EM LOCAL SEGURO (se perder, não consegue atualizar o app):
   keytool -genkeypair -keystore release.jks -alias direcaosegura -keyalg RSA -keysize 2048 -validity 36500
2. No GitHub: Settings > Secrets and variables > Actions, crie: KEYSTORE_BASE64 (arquivo em base64), KEYSTORE_PASSWORD, KEY_ALIAS, KEY_PASSWORD.
   (Windows PowerShell: [Convert]::ToBase64String([IO.File]::ReadAllBytes("release.jks")) | Set-Clipboard)
3. Aba Actions > "Release assinado (Play Store)" > Run workflow. Baixe o .aab (Play Store) e o .apk (venda direta).
4. Depois de ter a chave própria, apague app/direcaosegura.jks do repositório.

## 2. Login do Google para qualquer cliente
No Google Cloud Console (projeto do app):
- Ative a Google Drive API.
- Tela de consentimento OAuth: mude de "Teste" para "Em produção". O escopo drive.file não é sensível; qualquer pessoa passa a poder entrar.
- Preencha nome do app, e-mail de suporte e os links da Política de Privacidade e dos Termos (painel/politica-de-privacidade.html e termos-de-uso.html, publicados no GitHub Pages).
- Crie um ID de cliente Android para cada chave: (a) a sua chave de venda direta e (b) a chave de assinatura do Google Play (Play Console > Integridade do app). Nome do pacote: br.com.direcaosegura.

## 3. Avisos aos contatos (sem a permissão de SMS)
O app NÃO usa SEND_SMS (a Play Store restringe). Os avisos são:
- Automático e silencioso: o Google Drive envia um e-mail ao contato, com o texto do alerta (data, hora, localização) e o acesso à pasta de provas. Exige que o motorista tenha entrado com o Google e cadastrado o e-mail do contato.
- Um toque: notificação sem som que abre WhatsApp ou SMS com a mensagem pronta (o motorista toca em enviar).
Aviso honesto: um envio 100% automático por SMS ou WhatsApp, sem nenhum toque, não é permitido na Play Store.

## 4. Publicar na Play Store (pontos de atenção)
- Serviço em primeiro plano: declare os tipos câmera, microfone e localização e grave um vídeo mostrando o uso.
- Permissões sensíveis (câmera, microfone, localização): preencha a justificativa e mostre a política de privacidade.
- Transparência: o app mostra uma notificação fixa durante a gravação. Na descrição da loja, diga claramente que ele grava vídeo e áudio dentro do veículo e que o motorista deve avisar os passageiros. Apps que gravam pessoas escondido são recusados.
- Formulário "Segurança dos dados": coleta de localização, fotos/vídeos e áudio; dados NÃO enviados a servidores do desenvolvedor; compartilhamento com o Google (Drive) a pedido do usuário; usuário pode apagar os dados.
- Política de privacidade (URL pública) e Termos: preencha os campos entre [colchetes] nos dois arquivos e peça a revisão de um advogado.
- LGPD e passageiros: recomende o adesivo de aviso de gravação no carro.

## 5. Testes antes de vender
Teste em pelo menos: um celular simples (3 GB de RAM), um intermediário e um topo de linha; Samsung, Motorola e Xiaomi (cada marca tem regras próprias de bateria). Confira: gravar com a tela apagada por 30 minutos, alerta por palavra, e-mail de aviso, WhatsApp/SMS pelo toque, envio ao Drive.
