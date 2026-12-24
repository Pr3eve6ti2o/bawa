package com.bawa.wallet.discover

/** Learn library (15 Dec 2026): real crypto learning
 *  articles bundled offline, replacing the Browser Learn
 *  placeholder rows ("Using these links" / "What token
 *  approvals allow"). Original writing, safety-accurate:
 *  seed never shared or typed into websites, signing is
 *  consent, unlimited approvals flagged. Source text:
 *  noob-hunt/learn-articles.md. */
data class LearnArticle(
    val id: String,
    val title: String,
    val minutes: Int,
    val category: String,
    val summary: String,
    val paragraphs: List<String>,
)

object LearnArticles {
    val ALL: List<LearnArticle> = listOf(
        LearnArticle(
            id = "what-is-a-crypto-wallet",
            title = "What Is a Crypto Wallet?",
            minutes = 2,
            category = "Basics",
            summary = "Your keys, your coins, explained simply.",
            paragraphs = listOf(
                "A crypto wallet is an app that holds your keys. It does not hold coins the way a pocket holds cash. Your coins live on a public network, recorded for everyone to see. Your keys prove which coins are yours.",
                "Think of it like this. Your wallet address is like an account number. Anyone can see it and send coins to it. Your private key is like the only key to that account. Only the person with that key can move the coins.",
                "• Address: safe to share, used to receive • Private key: never share, used to send • Seed phrase: backup words that recreate your keys",
                "When you tap Send, the app uses your private key to sign the transaction. Signing means approving it with your key. The key itself never leaves your phone, and nobody needs to see it.",
                "This is called self-custody. You control your coins directly, with no bank in the middle. That also means there is no help desk that can reset access if you lose your backup. If you lose your phone and your seed phrase, the coins cannot be recovered.",
                "Keep your backup safe, and your wallet stays yours.",
            ),
        ),
        LearnArticle(
            id = "seed-phrase-safety",
            title = "Keep Your Seed Phrase Safe",
            minutes = 2,
            category = "Safety",
            summary = "Twelve words that control everything you own.",
            paragraphs = listOf(
                "Your seed phrase is a list of words, usually twelve or twenty-four. These words can recreate your whole wallet on any phone. Anyone who has them has full control of your coins. There is no password that can stop them.",
                "Treat the words like the master key to your money. Write them on paper, in order, and store the paper somewhere private and dry. Check the spelling carefully before you finish setup.",
                "• Never share your seed phrase with anyone • Never type it into a website • Never send it by message, email, or photo • Never store it in notes, screenshots, or cloud files",
                "No real support team will ever ask for these words. Bawa wallet will never ask for them outside the restore screen inside the app. If a website, message, or person asks, it is a scam. Stop and close it.",
                "Only enter your seed phrase when you are restoring your wallet inside the official app on your own phone. Even then, make sure nobody is watching your screen.",
                "If you think someone saw your words, move your coins to a new wallet with a new seed phrase as soon as you can. Do not wait.",
            ),
        ),
        LearnArticle(
            id = "passwords-seed-and-pin",
            title = "Password, Seed, and PIN",
            minutes = 2,
            category = "Safety",
            summary = "Three different locks, three different jobs.",
            paragraphs = listOf(
                "Your wallet has more than one lock, and they do different jobs. Mixing them up is common, so here is the simple version.",
                "Your PIN or fingerprint unlocks the app on this phone. It is quick and local. It protects you if someone picks up your phone. It cannot restore your wallet on a new phone.",
                "Your app password, if you set one, protects the wallet stored on this device. It helps keep your keys encrypted, meaning scrambled so they cannot be read without it. Like a PIN, it only works on this phone.",
                "Your seed phrase is different from both. It is the master backup for the wallet itself, not just this phone. With those words, the wallet can be restored anywhere. Without them, a lost or broken phone can mean lost coins.",
                "• PIN: unlocks this phone's app • Password: protects keys on this device • Seed phrase: restores the wallet anywhere",
                "Never use your seed phrase as a password on any website. Never type it where a password is asked. If a site asks for your seed phrase to log in, leave at once. That request is never legitimate.",
            ),
        ),
        LearnArticle(
            id = "sending-crypto-safely",
            title = "Send Crypto Without Mistakes",
            minutes = 2,
            category = "Safety",
            summary = "Check address and network before you confirm.",
            paragraphs = listOf(
                "Sending crypto is final. Once a transaction is confirmed on the network, it usually cannot be reversed, refunded, or cancelled. A few slow seconds of checking can save you from a costly mistake.",
                "Start with the address. Paste it or scan a QR code instead of typing it by hand. Then compare the first few and last few characters with the address you were given. Scam software can sometimes swap a copied address, so this check matters.",
                "Next, check the network. The coin, the address, and the network must all match what the receiver expects. Sending on the wrong network can make coins hard or impossible to recover, even if the address looks right.",
                "• Check the full address, start and end • Check the network name before confirming • Check the amount and the fee • Send a small test first for large amounts",
                "Read the review screen fully before you sign. Signing is your approval, and the app cannot undo it afterwards. If anything looks wrong, go back. There is no prize for rushing.",
                "For a new address or a large amount, send a small test, wait for it to arrive, then send the rest.",
            ),
        ),
        LearnArticle(
            id = "receiving-crypto",
            title = "How Receiving Crypto Works",
            minutes = 2,
            category = "Basics",
            summary = "Share your address, never your seed phrase.",
            paragraphs = listOf(
                "Receiving crypto is simple. You share your wallet address, and the sender sends coins to it. Your address is public information. Sharing it does not give anyone control of your wallet.",
                "Open Receive in the app, choose the coin and network, then show the QR code or copy the address. A QR code is just your address in picture form, so the sender can scan it instead of typing.",
                "Tell the sender exactly which network to use. The same address can exist on several networks, but coins sent on the wrong one may not show up where you expect. Agree on the network before they send.",
                "• Share your address or QR code freely • Agree on the coin and network first • Never share your seed phrase to receive • Wait for confirmations before trusting arrival",
                "You never need to pay a fee, sign a message, or enter your seed phrase to receive coins. If someone says you must, they are trying to scam you.",
                "After the sender sends, the coins may take a short time to appear. The network needs to confirm the transaction first. You can watch its status in your history.",
            ),
        ),
        LearnArticle(
            id = "gas-fees-explained",
            title = "Gas Fees, Explained Simply",
            minutes = 2,
            category = "Basics",
            summary = "Why every transaction costs a small fee.",
            paragraphs = listOf(
                "A gas fee is the cost of using a crypto network. When you send, swap, or approve something, computers on the network do work to record it. The fee pays for that work.",
                "The fee is not set by the wallet app. It depends on how busy the network is. When many people transact at once, fees rise. When the network is quiet, fees fall. Some networks are usually cheap, and others can become expensive at busy times.",
                "You pay the fee in the network's main coin. On Ethereum, that is ETH. On BNB Chain, it is BNB. This is true even if you are sending a different token, so you always need a little of the main coin in your wallet.",
                "• Busy network means higher fees • Fees are paid in the main coin • The wallet shows the fee before you sign • A failed transaction can still cost a fee",
                "Always read the fee on the review screen before confirming. If it looks far higher than expected, wait and try later, or check that you picked the right network.",
                "If you have no main coin for fees, your transaction cannot go through, even if you hold plenty of other tokens.",
            ),
        ),
        LearnArticle(
            id = "networks-and-chains",
            title = "Networks and Chains Explained",
            minutes = 2,
            category = "Networks",
            summary = "Same address, different networks, different coins.",
            paragraphs = listOf(
                "A network, also called a chain, is a separate system that records transactions. Ethereum, BNB Chain, Polygon, and Solana are different networks. Each has its own coins, fees, and rules.",
                "Your wallet can work on several networks at once. On many of them, your address looks the same. That can be confusing, because the balances are still separate. Coins on one network are not automatically available on another.",
                "Think of networks like different bank systems that happen to use the same account number format. Money in one system does not appear in the other just because the number matches.",
                "• Each network has separate balances • Each network has its own fee coin • The same address can exist on many networks • Sending needs the correct network selected",
                "This is why the network check matters so much. Before sending or receiving, make sure both sides mean the same network. A token with the same name can exist on several networks and still be separate.",
                "When a balance seems missing, first check which network you are viewing. Often the coins are there, just on a different network than the one on screen.",
            ),
        ),
        LearnArticle(
            id = "swaps-explained",
            title = "How Token Swaps Work",
            minutes = 2,
            category = "Trading",
            summary = "Trade one token for another in-app.",
            paragraphs = listOf(
                "A swap means trading one token for another directly from your wallet. For example, you give some ETH and receive a different token in return. There is no account to deposit into first. Your wallet signs the trade, and the network settles it.",
                "Before you confirm, the app shows an estimate of what you will receive. Prices move quickly, so the final amount can differ slightly. This difference is called slippage. The app sets a limit so the trade fails instead of completing at a much worse price.",
                "You will also pay a network fee for the swap, plus any fee shown on the review screen. Read every line before signing.",
                "• Check both tokens and the network • Check the estimated amount you receive • Check the fee before you sign • Expect small price changes, not exact quotes",
                "Some swaps first ask for a token approval. That is a separate permission step, explained in its own article. Read approval screens with extra care.",
                "Swaps are not guaranteed to make money, and token prices can fall after you trade. Only swap amounts you understand, and double-check token names, because fake tokens copy real names.",
            ),
        ),
        LearnArticle(
            id = "token-approvals-explained",
            title = "Token Approvals, Explained Simply",
            minutes = 3,
            category = "Safety",
            summary = "Permission that can put tokens at risk.",
            paragraphs = listOf(
                "An approval is permission you give a contract to spend a token from your wallet. A contract is a program on the network. Swaps and other apps often need this permission before they can move your token.",
                "Approving is not the same as sending. No coins move at that moment. But the permission stays active until you remove it, and the contract can spend up to the approved amount later.",
                "This is where risk hides. Some apps ask for an unlimited approval, meaning they can spend all of that token, now and in future. If that contract is faulty or malicious, your tokens can be taken without asking again.",
                "• Approvals let a contract spend your token • Unlimited approvals carry the most risk • Permission stays until you revoke it • Only approve apps you trust and expected",
                "Read every approval screen slowly. Check which token, which spender, and what amount. If the request is unlimited and you can set a smaller amount, prefer the smaller amount. If you did not expect an approval, reject it.",
                "Review your approvals from time to time and revoke ones you no longer use. Revoking costs a small network fee, but it closes an open door.",
                "Never approve just to make a warning go away. Signing is consent, and the network will honour it.",
            ),
        ),
        LearnArticle(
            id = "scams-and-phishing",
            title = "Spot Scams and Phishing",
            minutes = 3,
            category = "Safety",
            summary = "Fake sites and messages steal wallets daily.",
            paragraphs = listOf(
                "Most crypto theft does not break encryption. It tricks people into handing over access. This trickery is called phishing, and it arrives as fake websites, messages, emails, and social posts.",
                "Common tricks include a fake support account asking for your seed phrase, a copy of a real website that asks you to connect and sign, and a message saying your wallet will be frozen unless you act now. Urgency is the scammer's favourite tool.",
                "• No support team needs your seed phrase • Never type your seed phrase into a website • Check website addresses letter by letter • Be suspicious of urgent warnings and prizes",
                "Free giveaways that ask you to send coins first are scams. So are strangers offering to double your money or fix your wallet for you. Real companies do not work this way.",
                "Before signing anything, read what the screen actually says. A signature can approve spending or move assets, even if the website calls it a login or a claim. If you do not understand a request, reject it.",
                "Slow down, verify through official channels you opened yourself, and never let a stranger rush you. That pause stops most scams.",
            ),
        ),
        LearnArticle(
            id = "bridges-explained",
            title = "How Crypto Bridges Work",
            minutes = 2,
            category = "Networks",
            summary = "Move tokens between different networks safely.",
            paragraphs = listOf(
                "A bridge moves tokens from one network to another. You might hold a token on Ethereum but need it on Polygon, where fees are lower or an app you use lives. A bridge handles that move.",
                "Bridges work in different ways. Some lock your token on the first network and give you an equivalent token on the second. Others swap through pools of tokens held on both sides. Either way, you sign a transaction, wait, and receive tokens on the destination network.",
                "Bridging takes longer than a normal send and usually costs fees on one or both networks. The token you receive may be a bridged version, which is not always identical to the original.",
                "• Check the source and destination networks • Check the token you will receive • Expect fees and a waiting time • Start small when using a new bridge",
                "Only use bridges you reached through official links you trust. Fake bridge websites are a common scam, and they ask you to approve or sign away your tokens.",
                "Before confirming, read the review screen in full: networks, token, amount, and fee. If any detail is unclear, stop and check rather than signing and hoping.",
            ),
        ),
        LearnArticle(
            id = "reading-a-transaction",
            title = "Pending, Failed, or Done?",
            minutes = 2,
            category = "Basics",
            summary = "What your transaction status really means.",
            paragraphs = listOf(
                "After you sign, your transaction goes to the network to be recorded. Its status tells you where it is in that process. Understanding the three common states saves a lot of worry.",
                "Pending means the network has not finished recording it yet. This can take seconds or, on a busy network, much longer. A low fee can also slow things down. Do not send the same payment again while it is pending, or you might pay twice.",
                "Confirmed, or done, means the transaction is recorded and final. The receiver can rely on it. More confirmations over time make it even more firmly settled.",
                "Failed means the network rejected or could not complete the transaction. Your tokens do not move, but the network fee is usually still charged, because work was done trying.",
                "• Pending: wait, do not resend yet • Confirmed: recorded and final • Failed: tokens stay, fee may be lost • Check history for the transaction hash",
                "Every transaction has a hash, a unique ID you can look up on a public explorer to see its details. Sharing a hash is safe. It shows public information only.",
                "If a transaction stays pending for a very long time, check its hash before doing anything else.",
            ),
        ),
    )

    fun byId(id: String): LearnArticle? = ALL.firstOrNull { it.id == id }
}
