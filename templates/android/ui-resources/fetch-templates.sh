#!/bin/sh
# Fetch permissively licensed Android wallet UI templates for template
# creation. Each clone keeps its own licence file; credit the source
# and keep licence notices with any copied code. Copyleft, paid and
# no-licence resources are deliberately not fetched (see README.md).
set -eu
dest="${1:-android-ui-templates}"
mkdir -p "$dest"
for repo in \
  0xa3k5/token-icons \
  0xbebis/tokenassets \
  Aman035/wallet-ui-react \
  BitcoinDesign/Guide \
  EsmaeeilMoradi/ESM-Wallet \
  GunnarKarlsson/AndroidCryptoWallet \
  JErazo7/flutter-crypto-wallet \
  JideGuru/FlutterCryptoUI \
  MathRoda/DashCoin \
  MetaMask/metamask-design-system \
  MobileWalletProtocol/wallet-mobile-sdk \
  MonsieurZbanowanYY/Crypto-App-UI-Flutter \
  MonsieurZbanowanYY/NFT-Marketplace-App-UI-Flutter \
  RaheemJnr/pocket-node \
  ant-design/ant-design-web3 \
  ascenx/safe_wallet \
  coinbase/cds \
  crypblizz8/walletkit \
  cscoderr/crypto_wallet_app \
  darkresearch/mallory \
  fatihcandev/react-native-crypto-wallet-app \
  globalmpc/rwa-kit-flutter \
  iamEtornam/WalletUiApp \
  ibrahimsn98/android-eth-wallet \
  kalismeras61/flutter_wallet_ui \
  kitzen-io/assets \
  kursatkumsuz/crypto-portfolio-jetpack-compose \
  mrtnetwork/onchain_wallet \
  nimblehq/jetpack-compose-crypto \
  sovnari/aura-wallet \
  spothq/cryptocurrency-icons \
  tetherto/wdk-uikit-react-native \
  trustwallet/assets \
  trustwallet/wallet-core \
  vinnyhoward/rn-crypto-wallet
do
  name=$(printf "%s" "$repo" | tr "/" "_")
  if [ -d "$dest/$name/.git" ]; then echo "have $repo"; else git clone --depth 1 "https://github.com/$repo.git" "$dest/$name"; fi
done
echo "Fetched into $dest"
