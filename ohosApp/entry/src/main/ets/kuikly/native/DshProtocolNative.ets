import { cryptoFramework } from '@kit.CryptoArchitectureKit';

const HEX: string[] = ['0', '1', '2', '3', '4', '5', '6', '7', '8', '9', 'a', 'b', 'c', 'd', 'e', 'f'];
const TAG_BYTES = 16;

function hexToBytes(hex: string): Uint8Array {
  const out = new Uint8Array(hex.length / 2);
  for (let i = 0; i < out.length; i++) {
    out[i] = parseInt(hex.substr(i * 2, 2), 16);
  }
  return out;
}

function bytesToHex(bytes: Uint8Array): string {
  let out = '';
  for (let i = 0; i < bytes.length; i++) {
    out += HEX[bytes[i] >> 4] + HEX[bytes[i] & 0x0f];
  }
  return out;
}

function concat(a: Uint8Array, b: Uint8Array): Uint8Array {
  const out = new Uint8Array(a.length + b.length);
  out.set(a, 0);
  out.set(b, a.length);
  return out;
}

function bytesToBigInt(bytes: Uint8Array): bigint {
  let value = BigInt(0);
  for (let i = 0; i < bytes.length; i++) {
    value = (value << BigInt(8)) | BigInt(bytes[i]);
  }
  return value;
}

function bigIntToBytes(value: bigint): Uint8Array {
  let hex = value.toString(16);
  while (hex.length < 64) {
    hex = '0' + hex;
  }
  return hexToBytes(hex);
}

function aesKey(raw: Uint8Array): cryptoFramework.SymKey {
  return cryptoFramework.createSymKeyGenerator('AES256').convertKeySync({ data: raw });
}

export function protocolCryptoCall(requestJson: string): string {
  const req = JSON.parse(requestJson) as Record<string, Object>;
  const op = `${req['op'] ?? ''}`;
  if (op === 'random') {
    const size = Number(req['size'] ?? 0);
    const data = cryptoFramework.createRandom().generateRandomSync(size).data;
    return JSON.stringify({ value: bytesToHex(data) });
  }
  if (op === 'sha256') {
    const md = cryptoFramework.createMd('SHA256');
    md.updateSync({ data: hexToBytes(`${req['data'] ?? ''}`) });
    return JSON.stringify({ value: bytesToHex(md.digestSync().data) });
  }
  if (op === 'hkdf') {
    const kdf = cryptoFramework.createKdf('HKDF|SHA256|EXTRACT_AND_EXPAND');
    const spec: cryptoFramework.HKDFSpec = {
      algName: 'HKDF',
      key: hexToBytes(`${req['ikm'] ?? ''}`),
      salt: hexToBytes(`${req['salt'] ?? ''}`),
      info: hexToBytes(`${req['info'] ?? ''}`),
      keySize: Number(req['size'] ?? 32),
    };
    return JSON.stringify({ value: bytesToHex(kdf.generateSecretSync(spec).data) });
  }
  if (op === 'aesSeal' || op === 'aesOpen') {
    const key = aesKey(hexToBytes(`${req['key'] ?? ''}`));
    const iv = hexToBytes(`${req['nonce'] ?? ''}`);
    const aad = hexToBytes(`${req['aad'] ?? ''}`);
    const cipher = cryptoFramework.createCipher('AES256|GCM|NoPadding');
    if (op === 'aesSeal') {
      const params: cryptoFramework.GcmParamsSpec = {
        algName: 'GcmParamsSpec',
        iv: { data: iv },
        aad: { data: aad },
        authTag: { data: new Uint8Array(TAG_BYTES) },
      };
      cipher.initSync(cryptoFramework.CryptoMode.ENCRYPT_MODE, key, params);
      const encrypted = cipher.doFinalSync({ data: hexToBytes(`${req['plain'] ?? ''}`) }).data;
      return JSON.stringify({ value: bytesToHex(concat(encrypted, params.authTag.data)) });
    }
    const sealed = hexToBytes(`${req['body'] ?? ''}`);
    const body = sealed.subarray(0, sealed.length - TAG_BYTES);
    const tag = sealed.subarray(sealed.length - TAG_BYTES);
    const params: cryptoFramework.GcmParamsSpec = {
      algName: 'GcmParamsSpec',
      iv: { data: iv },
      aad: { data: aad },
      authTag: { data: tag },
    };
    cipher.initSync(cryptoFramework.CryptoMode.DECRYPT_MODE, key, params);
    return JSON.stringify({ value: bytesToHex(cipher.doFinalSync({ data: body }).data) });
  }
  if (op === 'x25519Keypair') {
    const generator = cryptoFramework.createAsyKeyGenerator('X25519');
    const pair = generator.generateKeyPairSync();
    const pri = pair.priKey.getEncoded().data;
    const pub = pair.pubKey.getEncoded().data;
    return JSON.stringify({ private: bytesToHex(pri), public: bytesToHex(pub) });
  }
  if (op === 'x25519Shared') {
    const priSpec: cryptoFramework.X25519PriKeySpec = {
      algName: 'X25519',
      specType: cryptoFramework.AsyKeySpecType.PRIVATE_KEY_SPEC,
      sk: bytesToBigInt(hexToBytes(`${req['private'] ?? ''}`)),
    };
    const pubSpec: cryptoFramework.X25519PubKeySpec = {
      algName: 'X25519',
      specType: cryptoFramework.AsyKeySpecType.PUBLIC_KEY_SPEC,
      pk: bytesToBigInt(hexToBytes(`${req['public'] ?? ''}`)),
    };
    const pri = cryptoFramework.createAsyKeyGeneratorBySpec(priSpec).generatePriKeySync();
    const pub = cryptoFramework.createAsyKeyGeneratorBySpec(pubSpec).generatePubKeySync();
    const shared = cryptoFramework.createKeyAgreement('X25519').generateSecretSync(pri, pub).data;
    return JSON.stringify({ value: bytesToHex(bigIntToBytes(bytesToBigInt(shared))) });
  }
  throw new Error(`unknown crypto op ${op}`);
}
