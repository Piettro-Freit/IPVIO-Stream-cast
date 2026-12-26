# Transmitir para a TV (Chromecast / Google TV) no celular

## Como usar
1. Celular e TV no mesmo Wi-Fi.
2. Abra um canal, filme ou episódio. Toque na tela e depois no ícone de transmissão (canto superior direito).
3. Escolha o aparelho. No Android 17, permita o acesso à rede local.
4. "Assistir no celular" volta para o player normal (filmes continuam de onde pararam).

## O que funciona no Chromecast
- TV ao vivo do Xtream Codes (o app pede o canal em HLS, `.m3u8`), HLS, DASH e MP4.
- MKV só em alguns aparelhos; AVI e MPEG-TS fora do padrão Xtream não funcionam.
- O Chromecast busca o stream direto no provedor. Se o provedor não liberar CORS em HLS, ou exigir um
  User-Agent próprio, a transmissão falha mesmo que o player do celular funcione.
- Áudio AC3/E-AC3/DTS depende da TV. Legendas e troca de faixa de áudio não vão para a TV.

## Limites
- Precisa do Google Play Services (o botão não aparece sem ele).
- `play-services-cast-framework` é uma biblioteca proprietária do Google e o app é GPL-3.0: resolva essa
  questão de licença antes de distribuir o APK publicamente.
