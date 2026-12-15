import { cryptoFramework } from '@kit.CryptoArchitectureKit';
import { http } from '@kit.NetworkKit';
import { notificationManager } from '@kit.NotificationKit';
import { common, wantConstant, Want } from '@kit.AbilityKit';
import { fileUri } from '@kit.CoreFileKit';
import fs from '@ohos.file.fs';
import { DshOhosContext, pathExists } from './DshOhosContext';
import { toArrayBuffer, utf8Decode, utf8Encode } from './DshBytes';
import { mapOf } from './DshJson';

const HEX: string[] = ['0', '1', '2', '3', '4', '5', '6', '7', '8', '9', 'a', 'b', 'c', 'd', 'e', 'f'];
const TAG_BYTES = 16;

interface ArtifactCacheItem {
  name: string;
  size: number;
  mtime: number;
}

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


export function protocolHttpCall(requestJson: string, done: (result: Record<string, Object>) => void): void {
  const req = JSON.parse(requestJson) as Record<string, Object>;
  const methodName = `${req['method'] ?? 'GET'}`.toUpperCase();
  let method = http.RequestMethod.GET;
  if (methodName === 'POST') {
    method = http.RequestMethod.POST;
  } else if (methodName === 'DELETE') {
    method = http.RequestMethod.DELETE;
  } else if (methodName === 'PUT') {
    method = http.RequestMethod.PUT;
  }
  const header: Record<string, string> = {};
  const rawHeaders = req['headers'];
  if (rawHeaders !== undefined && rawHeaders !== null) {
    const map = rawHeaders as Record<string, Object>;
    Object.keys(map).forEach((key) => {
      header[key] = `${map[key] ?? ''}`;
    });
  }
  const options: http.HttpRequestOptions = { method: method, header: header, connectTimeout: 10000, readTimeout: 15000 };
  if (typeof req['body'] === 'string') {
    options.extraData = req['body'] as string;
  }
  const client = http.createHttp();
  client.request(`${req['url'] ?? ''}`, options, (err: Object, resp: http.HttpResponse) => {
    try {
      if (err) {
        done(mapOf(['status', 'body'], [0, '']));
        return;
      }
      const body = typeof resp.result === 'string' ? resp.result as string : JSON.stringify(resp.result);
      done(mapOf(['status', 'body'], [Number(resp.responseCode), body]));
    } finally {
      client.destroy();
    }
  });
}

function secretsPath(): string {
  return `${DshOhosContext.filesDir()}/protocol-secrets.bin`;
}

function secretsKeyHex(): string {
  const keyPath = `${DshOhosContext.filesDir()}/protocol-secrets.key`;
  if (pathExists(keyPath)) {
    const f = fs.openSync(keyPath, fs.OpenMode.READ_ONLY);
    try {
      const stat = fs.statSync(f.fd);
      const buf = new ArrayBuffer(stat.size);
      fs.readSync(f.fd, buf);
      return utf8Decode(new Uint8Array(buf));
    } finally {
      fs.closeSync(f);
    }
  }
  const key = bytesToHex(cryptoFramework.createRandom().generateRandomSync(32).data);
  const f = fs.openSync(keyPath, fs.OpenMode.READ_WRITE | fs.OpenMode.CREATE | fs.OpenMode.TRUNC);
  try {
    fs.writeSync(f.fd, toArrayBuffer(utf8Encode(key)));
  } finally {
    fs.closeSync(f);
  }
  return key;
}

export function protocolSecretsCall(requestJson: string): string {
  const req = JSON.parse(requestJson) as Record<string, Object>;
  const op = `${req['op'] ?? ''}`;
  const path = secretsPath();
  if (op === 'save') {
    const key = secretsKeyHex();
    const nonce = bytesToHex(cryptoFramework.createRandom().generateRandomSync(12).data);
    const sealedReq = JSON.stringify({ op: 'aesSeal', key: key, nonce: nonce, plain: bytesToHex(utf8Encode(JSON.stringify(req))), aad: '' });
    const sealed = JSON.parse(protocolCryptoCall(sealedReq)) as Record<string, Object>;
    const file = fs.openSync(path, fs.OpenMode.READ_WRITE | fs.OpenMode.CREATE | fs.OpenMode.TRUNC);
    try {
      fs.writeSync(file.fd, toArrayBuffer(utf8Encode(JSON.stringify({ nonce: nonce, sealed: `${sealed['value'] ?? ''}` }))));
    } finally {
      fs.closeSync(file);
    }
    return JSON.stringify({ ok: true });
  }
  if (op === 'clear') {
    try {
      if (pathExists(path)) {
        fs.unlinkSync(path);
      }
    } catch (error) {
    }
    return JSON.stringify({ ok: true });
  }
  if (!pathExists(path)) {
    return '{}';
  }
  const f = fs.openSync(path, fs.OpenMode.READ_ONLY);
  let text = '';
  try {
    const stat = fs.statSync(f.fd);
    const buf = new ArrayBuffer(stat.size);
    fs.readSync(f.fd, buf);
    text = utf8Decode(new Uint8Array(buf));
  } finally {
    fs.closeSync(f);
  }
  const outer = JSON.parse(text) as Record<string, Object>;
  const openReq = JSON.stringify({ op: 'aesOpen', key: secretsKeyHex(), nonce: `${outer['nonce'] ?? ''}`, body: `${outer['sealed'] ?? ''}`, aad: '' });
  const opened = JSON.parse(protocolCryptoCall(openReq)) as Record<string, Object>;
  return utf8Decode(hexToBytes(`${opened['value'] ?? ''}`));
}

export function protocolArtifactsCall(requestJson: string): string {
  const req = JSON.parse(requestJson) as Record<string, Object>;
  const op = `${req['op'] ?? ''}`;
  const dir = `${DshOhosContext.filesDir()}/bus-artifacts`;
  if (!pathExists(dir)) {
    fs.mkdirSync(dir, true);
  }
  const fileName = `${req['fileName'] ?? ''}`;
  if (fileName.length === 0 || fileName.indexOf('/') >= 0 || fileName.indexOf('..') >= 0) {
    return JSON.stringify({ path: '' });
  }
  const path = `${dir}/${fileName}`;
  if (op === 'cached') {
    if (pathExists(path)) {
      const stat = fs.statSync(path);
      if (stat.size > 0) {
        return JSON.stringify({ path: path });
      }
    }
    return JSON.stringify({ path: '' });
  }
  if (op === 'write') {
    const temp = `${path}.tmp`;
    const f = fs.openSync(temp, fs.OpenMode.READ_WRITE | fs.OpenMode.CREATE | fs.OpenMode.TRUNC);
    try {
      fs.writeSync(f.fd, toArrayBuffer(hexToBytes(`${req['bytes'] ?? ''}`)));
    } finally {
      fs.closeSync(f);
    }
    fs.renameSync(temp, path);
    try {
      const names = fs.listFileSync(dir);
      const items: ArtifactCacheItem[] = [];
      let total = 0;
      for (let i = 0; i < names.length; i++) {
        const name = names[i];
        if (name.endsWith('.tmp')) {
          continue;
        }
        const stat = fs.statSync(`${dir}/${name}`);
        items.push({ name: name, size: stat.size, mtime: stat.mtime });
        total += stat.size;
      }
      // 上限与 shared 的 BUS_ARTIFACT_CACHE_LIMIT_BYTES 保持一致
      const limit = 200 * 1024 * 1024;
      if (total > limit) {
        items.sort((a, b) => a.mtime - b.mtime);
        for (let i = 0; i < items.length && total > limit; i++) {
          if (items[i].name === fileName) {
            continue;
          }
          try {
            fs.unlinkSync(`${dir}/${items[i].name}`);
            total -= items[i].size;
          } catch (error) {
          }
        }
      }
    } catch (error) {
    }
    return JSON.stringify({ path: path });
  }
  return JSON.stringify({ path: '' });
}


export function protocolNotifyCall(requestJson: string): void {
  const req = JSON.parse(requestJson) as Record<string, Object>;
  const context = DshOhosContext.require();
  const publish = (): void => {
    const content: notificationManager.NotificationContent = {
      notificationContentType: notificationManager.ContentType.NOTIFICATION_CONTENT_BASIC_TEXT,
      normal: {
        title: `${req['title'] ?? 'AgentBus'}`,
        text: `${req['body'] ?? ''}`,
        additionalText: '',
      },
    };
    const request: notificationManager.NotificationRequest = {
      id: Number(req['id'] ?? 1),
      content: content,
    };
    notificationManager.publish(request).catch(() => {
    });
  };
  notificationManager.requestEnableNotification(context).then(() => {
    publish();
  }).catch(() => {
  });
}

export function protocolOpenFileCall(requestJson: string, done: (result: Record<string, Object>) => void): void {
  const req = JSON.parse(requestJson) as Record<string, Object>;
  const path = `${req['path'] ?? ''}`;
  if (path.length === 0 || !pathExists(path)) {
    done(mapOf(['state'], ['missing']));
    return;
  }
  try {
    const context = DshOhosContext.require() as common.UIAbilityContext;
    const uri = fileUri.getUriFromPath(path);
    const want: Want = {
      action: 'ohos.want.action.viewData',
      uri: uri,
      type: `${req['contentType'] ?? '*/*'}`,
      flags: wantConstant.Flags.FLAG_AUTH_READ_URI_PERMISSION,
    };
    context.startAbility(want).then(() => {
      done(mapOf(['state'], ['opened']));
    }).catch(() => {
      done(mapOf(['state'], ['no_handler']));
    });
  } catch (error) {
    done(mapOf(['state'], ['failed']));
  }
}
