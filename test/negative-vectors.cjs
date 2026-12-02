// Shared negative extended-key vectors — the single source of truth
// for the invalid extended keys the test suites must reject.
// Previously this object lived inline in test/smoke.test.js and
// tests/negative-inputs.test.mjs re-parsed it out of that file with a
// regex, so the two could drift — or the regex could silently match
// nothing. Both suites now require this file instead.
// CommonJS so test/smoke.test.js can require() it directly and the
// .mjs suites can load it via createRequire.
"use strict";

const NEGATIVE = {
  INVALID_POINT_XPUB: "xpub661MyMwAqRbcEiHjdqucEvuyGAa8tYnEKNxRSHb554CQxfEJMwdTpYQHEgAeZQboMtDL9SK3y1FCbzvT2RNhXd5KBJDrFehG9Goe8ZB39VV",
  POINT_X_EQ_P: "xpub661MyMwAqRbcEiHjdqucEvuyGAa8tYnEKNxRSHb554CQxfEJMwdTpYQHEgAeZQboMtDL9SK3y1FCbzvT2RNhXd5KBJDrFehFQTHQfokME85",
  POINT_X_EQ_P_MINUS_1: "xpub661MyMwAqRbcEiHjdqucEvuyGAa8tYnEKNxRSHb554CQxfEJMwdTpYQHEgAeZQboMtDL9SK3y1FCbzvT2RNhXd5KBJDrFehFQTHQfgQLwyn",
  POINT_X_EQ_5: "xpub661MyMwAqRbcEiHjdqucEvuyGAa8tYnEKNxRSHb554CQxfEJMwdTpYQHEeDuPB9mWTY71cjM4RdCegKg7JkysvESPf9k1W1N9coFecKmneJ",
  // M-02: POINT_X_EQ_1 and G_XPUB are the BIP-32 test-vector xpubs
  // re-versioned to the zpub version bytes (same key data, valid
  // checksum). They must stay zpubs: btc is BIP-84 zpub only, so the
  // xpub form is rejected at the version step before the point check
  // in §11 can run. The other POINT_X_EQ_* vectors stay xpubs: their
  // bad-point rejection fires before the version check.
  POINT_X_EQ_1: "zpub6jftahH18ngZwJfyJZUrf76yc6s2mnmE9bzs15Nqq4xB4rrksFxb4fiZH495NzTcKjmiWZvTykLJRFYoYhb1UPbe8LYbBKeLh4vYRLMSZ92",
  POINT_X_EQ_0: "xpub661MyMwAqRbcEiHjdqucEvuyGAa8tYnEKNxRSHb554CQxfEJMwdTpYQHEeDuPB9mWTY71cjM4RdCegKg7JkysvESPf9k1W1N9coFe5gztYV",
  G_XPUB: "zpub6jftahH18ngZwJfyJZUrf76yc6s2mnmE9bzs15Nqq4xB4rrksFxb4fiZH54hAGr8wvTh1y4Zv3bijdXQdTTG93ktsf4Y1MdwxyxaMA25fjD",
  DEPTH0_FINGERPRINT: "xpub661MyMwTWkfYbGsHSkBPfK8hV3UhGjbN4hYBHFNRsZRFaUa3Eg5jKNwq1HMHBXDCDy9zSQTnhJgVAJY3gs8sTpDdrNWrHzwdEoY7Lf6dzxA",
  DEPTH0_CHILD: "xpub661MyMwAqRbcHG7iAofhFTywCv8fdScxFvDJvpPZrQfnYjTChfcdCM7UWu179f4DmYcB4d3xuhXR1fFqeykXjsYQFQ9WHho2G6GX5dSHoAV",
  TV1_XPRV: "xprv9s21ZrQH143K3QTDL4LXw2F7HEK3wJUD2nW2nRk4stbPy6cq3jPPqjiChkVvvNKmPGJxWUtg6LnF5kejMRNNU3TGtRBeJgk33yuGBxrMPHi",
  ZPRV: "zprvAdG4iTXWBoARxkkzNpNh8r6Qag3irQB8PzEMkAFeTRXxHpbF9z4QgEvBRmfvqWvGp42t42nvgGpNgYSJA9iefm1yYNZKEm7z6qUWCroSQnE",
  TV5_BAD: "xprv9s21ZrQH143K3QTDL4LXw2F7HEK3wJUD2nW2nRk4stbPy6cq3jPPqjiChkVvvNKmPGJxWUtg6LnF5kejMRNNU3TGtRBeJgk33yuGBxrMPHL",
  TV5_VER: "xpub661MyMwAqRbcEYS8w7XLSVeEsBXy79zSzH1J8vCdxAZningWLdN3zgtU6LBpB85b3D2yc8sfvZU521AAwdZafEz7mnzBBsz4wKY5fTtTQBm",
  // T40-F2: the two further documented private versions (0295b005,
  // 02aa7a99) re-versioned from the ETH fixture with the same key data.
  VER_0295B005: "YprvAUcRCyQ3qDCdyfFffou2tZLydpCn5NWe8YhoeoBGhyfK833zgehK7d972cxHm7HTEbjC2XT68GhGxdVbiWQ5jER4GR2egAtGcgBtB4bVYDG",
  VER_02AA7A99: "ZprvAoSgWe4xytk7pxSnWAgf6eSUonME1zW93fE2SC5A5z3CB8sDwJrsjgoF3pusm1wNeEqzn13eaw3pqv7ASCp6XU6f8kj5G5hktQFXZczz4kw",
  ZPUB84: "zpub6rFR7y4Q2AijBEqTUquhVz398htDFrtymD9xYYfG1m4wAcvPhXNfE3EfH1r1ADqtfSdVCToUG868RvUUkgDKf31mGDtKsAYz2oz2AGutZYs",
  ETH_BAD_CHECKSUM: "xpub6BsRBaXawwf5vGydzpBSDXrQJ5rZKrZQGPTWkXRTWXz1KZ11D8TixEwX3uBWHwZE1DzQJuyLT9hgZcp4bFKfYNCx5cYCYBQqP5jbxcVQumd",
  // T45 F-T45-1: the fixture BTC zpub re-serialised with altered metadata
  // (same key bytes, valid checksum). DEPTH4 is a depth-4 key, CHILD1 is
  // depth 3 with a non-hardened child number, FP0 is depth 3 with a
  // zeroed parent fingerprint. All are published-fixture derivations;
  // none is a live key.
  DEPTH4_ZPUB: "zpub6tFcEgUKSnQzcFPsmVysxL1vYiDfSrez7cyck8yvKRTtSdwzGcoPVAGZeGCWTMyC2j6KMR5trBBk1jG5m7jyBM3158Eq9LL48ziLdu8iQaN",
  DEPTH3_CHILD1_ZPUB: "zpub6rNUNtxJEUjzo2bPGUHCejKYhEsFV2PFzG76roukRqaMboE5a4HD5HQAAvnFhd5eiw3GFxJhW7cUNrjLMg6yKE5n6ttiuApu9pp86QsUfbr",
  DEPTH3_FP0_ZPUB: "zpub6qKJA3qD7NEXinvr8asbSfpC53RQfkFHL5U9QZQHo5Uh6NDZUQAWN5ty5YoVKgqdBKxoRvbgTQQsXFAp8CpDbboZCcJtmgm8ash5ufyU25Y",
  // T45 F-T45-1: a REAL account-1 BTC zpub (m/84'/0'/1') derived from the
  // repo's published test-vector mnemonic with bip_utils 2.12.2, the
  // account-1 xpub re-versioned to the zpub version bytes (same key
  // data, valid checksum). Its index-0 address is
  // bc1qn5edktucrclgejfrs9wffyy50uqfuad2ylshtd — a real account-1
  // address, not the account-0 fixture address. Public test material
  // only; never for funds. M-02: it must be a zpub, because btc is
  // BIP-84 zpub only and an account-1 xpub is rejected at the version
  // step before the account-level check can run.
  ACCOUNT1_XPUB: "zpub6rNUNtxSa9Gxx5L51QWK3E3AP8PpsbfV1VRvtWAUD8G9qjFixDpKmp5fJrzsASjjgk8snhMMSdHZG5ehtMysPm8qn2qHhHWuYPofXZ9hAxt",
};

module.exports = { NEGATIVE };
