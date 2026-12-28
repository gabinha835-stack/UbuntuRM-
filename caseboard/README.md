# CaseBoard

Celular/tablet como central de controle, TV como mural, sincronizados em tempo real.

## Executar

Requer Node.js 22.13 ou mais novo. Não precisa de conta em nenhum serviço externo.

```bash
npm ci
npm run build
npm start          # http://localhost:3000
```

1. Na TV (ou outra janela), abra `http://IP-DO-COMPUTADOR:3000/tv`.
2. No celular, na mesma rede Wi-Fi, escaneie o QR Code.
3. Crie a conta e uma investigação. Se precisou criar uma investigação primeiro, escaneie de novo ou digite o código em **Gerir → Conectar TV**.

Se o celular não abrir, libere a porta 3000 no firewall. Se o QR apontar para o IP errado, defina `PUBLIC_URL=http://seu-ip:3000`.

Desenvolvimento: `npm run server` em um terminal e `npm run dev` em outro. Testes: `npm test`.

## Controles na TV

Setas movem o mural, `+`/`-` ajustam o zoom e `0` enquadra tudo. O mouse arrasta e dá zoom. As abas do celular (Mural, Tempo, Mapa) trocam a tela da TV, e **Destacar na TV** foca um cartão.

## Publicar

Use um host que rode Docker **com disco persistente** (Render, Railway, Fly.io, VPS):

1. Envie o projeto e faça o deploy pelo `Dockerfile`.
2. Monte um volume em `/data` (sem ele, os dados somem a cada deploy).
3. Ative HTTPS e defina `PUBLIC_URL=https://seu-dominio` e `TRUST_PROXY=1`.

Vercel e Netlify não servem para este servidor (WebSocket e disco). Rode uma única instância.

Variáveis: `PORT`, `DATA_DIR`, `PUBLIC_URL`, `TRUST_PROXY`.
Backup: pare o servidor e copie a pasta de dados inteira.

## Arquitetura

| Parte | Onde |
|---|---|
| API, WebSocket, permissões, pareamento | `server/index.js` |
| Banco SQLite | `server/db.js` |
| Cliente e sincronização | `src/api.ts` |
| Mural (compartilhado) | `src/Board.tsx` |
| Linha do tempo e mapa | `src/Views.tsx` |
| Celular/tablet | `src/Control.tsx` |
| TV | `src/TV.tsx` |

## Segurança

- Investigações privadas; papéis de dono, editor e leitor.
- Senhas com scrypt; tokens guardados em hash.
- A TV acessa uma única investigação e pode ser desconectada.
- Arquivos entregues por link assinado, que expira em cerca de 12 horas.
- Sem coleta automática de dados e sem reconhecimento facial.
- Os arquivos **não são criptografados em disco**.

## Limitações

- Precisa de conexão com o servidor (não há modo offline).
- Não há recuperação de senha nem verificação de e-mail.
- O mapa usa blocos do OpenStreetMap (requer internet; respeite a política de uso deles). Não há busca de endereço: toque no mapa ou informe coordenadas.
- Edições simultâneas do mesmo campo: vale a última.
- Apps nativos não incluídos: no Android e iOS, use pelo navegador ("Adicionar à tela inicial").
