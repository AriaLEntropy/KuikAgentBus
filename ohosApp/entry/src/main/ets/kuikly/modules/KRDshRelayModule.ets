import { KRAny, KuiklyRenderBaseModule, KuiklyRenderCallback } from '@kuikly-open/render';
import { mapOf, moduleParams } from '../native/DshJson';
import { scanRelayQr } from '../native/DshQrScan';
import { DshRelayNativeState, DshRelayRuntime } from '../native/DshRelayRuntime';
import { DshOhosContext, dshError, dshLog } from '../native/DshOhosContext';
import { protocolArtifactsCall, protocolCryptoCall, protocolHttpCall, protocolNotifyCall, protocolOpenFileCall, protocolSecretsCall } from '../native/DshProtocolNative';
import { webSocket } from '@kit.NetworkKit';
import { callbackHasError, webSocketText } from '../native/DshBytes';

export class KRDshRelayModule extends KuiklyRenderBaseModule {
  static readonly MODULE_NAME = 'DshRelayModule';
  private stateListener: ((state: DshRelayNativeState) => void) | null = null;
  private stateSlot: string = '';
  private readonly protocolSockets: Map<string, webSocket.WebSocket> = new Map();

  syncMode(): boolean {
    return true;
  }

  call(method: string, params: KRAny, callback: KuiklyRenderCallback | null): KRAny {
    switch (method) {
      case 'scanAndPair':
        this.scanAndPair(callback);
        return null;
      case 'connect':
        this.listen(callback);
        DshRelayRuntime.shared.connect();
        return null;
      case 'disconnect':
        DshRelayRuntime.shared.disconnect();
        return null;
      case 'retryNow':
        DshRelayRuntime.shared.retryNow();
        return null;
      case 'forget':
        this.forget(callback);
        return null;
      case 'status':
        return JSON.stringify(DshRelayRuntime.shared.current().toMap());
      case 'subscribe':
        this.listen(callback);
        return null;
      case 'protocolCrypto': {
        const raw = typeof params === 'string' ? params : JSON.stringify(moduleParams(params as Object));
        return protocolCryptoCall(raw);
      }
      case 'protocolSecrets': {
        const raw = typeof params === 'string' ? params : JSON.stringify(moduleParams(params as Object));
        return protocolSecretsCall(raw);
      }
      case 'protocolArtifacts': {
        const raw = typeof params === 'string' ? params : JSON.stringify(moduleParams(params as Object));
        return protocolArtifactsCall(raw);
      }
      case 'protocolNotify': {
        const raw = typeof params === 'string' ? params : JSON.stringify(moduleParams(params as Object));
        protocolNotifyCall(raw);
        return null;
      }
      case 'protocolOpenFile': {
        const raw = typeof params === 'string' ? params : JSON.stringify(moduleParams(params as Object));
        const slot = DshOhosContext.bindOnce((value: Record<string, Object>) => {
          callback?.(value);
        });
        protocolOpenFileCall(raw, (result: Record<string, Object>) => {
          DshOhosContext.postToMain(slot, result);
        });
        return null;
      }
      case 'protocolHttp': {
        const raw = typeof params === 'string' ? params : JSON.stringify(moduleParams(params as Object));
        const slot = DshOhosContext.bindOnce((value: Record<string, Object>) => {
          callback?.(value);
        });
        protocolHttpCall(raw, (result: Record<string, Object>) => {
          DshOhosContext.postToMain(slot, result);
        });
        return null;
      }
      case 'protocolSocketConnect': {
        this.protocolSocketConnect(params, callback);
        return null;
      }
      case 'protocolSocketDisconnect': {
        const value = typeof params === 'string' ? JSON.parse(params) as Record<string, Object> : moduleParams(params as Object);
        const id = `${value['connectionId'] ?? ''}`;
        const ws = this.protocolSockets.get(id);
        this.protocolSockets.delete(id);
        try {
          ws?.close({ code: 1000, reason: 'client closed' });
        } catch (error) {
        }
        return null;
      }
      default:
        void moduleParams(params as Object);
        return null;
    }
  }

  private protocolSocketConnect(params: KRAny, callback: KuiklyRenderCallback | null): void {
    const value = typeof params === 'string' ? JSON.parse(params) as Record<string, Object> : moduleParams(params as Object);
    const id = `${value['connectionId'] ?? ''}`;
    const url = `${value['url'] ?? ''}`;
    if (id.length === 0 || url.length === 0 || !callback) {
      return;
    }
    const slot = DshOhosContext.bindSlot((event: Record<string, Object>) => {
      callback(event);
    });
    const ws = webSocket.createWebSocket();
    this.protocolSockets.set(id, ws);
    ws.on('open', (err: Object) => {
      if (!callbackHasError(err)) {
        DshOhosContext.postToMain(slot, mapOf(['kind'], ['OPEN']));
      }
    });
    ws.on('message', (err: Object, data: Object) => {
      const text = webSocketText(err, data);
      if (text.length > 0) {
        DshOhosContext.postToMain(slot, mapOf(['kind', 'data'], ['FRAME', text]));
      }
    });
    ws.on('close', () => {
      this.protocolSockets.delete(id);
    });
    ws.on('error', (error: Object) => {
      this.protocolSockets.delete(id);
      DshOhosContext.postToMain(slot, mapOf(['kind'], ['ERROR']));
    });
    const headers: Record<string, string> = {};
    const rawHeaders = value['headers'];
    if (rawHeaders !== undefined && rawHeaders !== null) {
      const map = rawHeaders as Record<string, Object>;
      Object.keys(map).forEach((key) => {
        headers[key] = `${map[key] ?? ''}`;
      });
    }
    const options: webSocket.WebSocketRequestOptions = {};
    options.header = headers;
    ws.connect(url, options).catch(() => {
      DshOhosContext.postToMain(slot, mapOf(['kind'], ['ERROR']));
    });
  }

  private scanAndPair(callback: KuiklyRenderCallback | null): void {
    dshLog('scanAndPair start');
    if (!callback) {
      return;
    }
    const slot = DshOhosContext.bindOnce((value: Record<string, Object>) => {
      callback(value);
    });
    scanRelayQr().then((qr: string) => {
      dshLog(`scanAndPair qrLength=${qr.length}`);
      if (qr.length === 0) {
        dshLog('scanAndPair cancelled empty qr');
        DshOhosContext.postToMain(slot, mapOf(['ok', 'message'], [false, '已取消扫码']));
        return;
      }
      return DshRelayRuntime.shared.pairFromQr(qr).then((result) => {
        const ok = result['ok'] === true;
        dshLog(`scanAndPair done ok=${ok} message=${result['message'] ?? ''}`);
        DshOhosContext.postToMain(slot, result);
      });
    }).catch((error: Object) => {
      dshError('scanAndPair failed', error);
      const message = error instanceof Error ? error.message : '已取消扫码';
      DshOhosContext.postToMain(slot, mapOf(['ok', 'message'], [false, message]));
    });
  }

  private forget(callback: KuiklyRenderCallback | null): void {
    const slot = callback ? DshOhosContext.bindOnce((value: Record<string, Object>) => {
      callback(value);
    }) : '';
    DshRelayRuntime.shared.forget().then(() => {
      if (slot.length > 0) {
        DshOhosContext.postToMain(slot, mapOf(['ok'], [true]));
      }
    });
  }

  private listen(callback: KuiklyRenderCallback | null): void {
    if (this.stateSlot.length > 0) {
      DshOhosContext.unbindSlot(this.stateSlot);
      this.stateSlot = '';
    }
    if (this.stateListener) {
      DshRelayRuntime.shared.removeListener(this.stateListener);
      this.stateListener = null;
    }
    if (!callback) {
      return;
    }
    const slot = DshOhosContext.bindSlot((value: Record<string, Object>) => {
      callback(value);
    });
    this.stateSlot = slot;
    const listener = (state: DshRelayNativeState) => {
      DshOhosContext.postToMain(slot, state.toMap());
    };
    this.stateListener = listener;
    DshRelayRuntime.shared.addListener(listener);
  }
}
