import { useEffect, useRef, useState } from 'react';
import { Button } from '../ui/components/button';

type JsQR = typeof import('jsqr').default;

/** Thrown when the jsQR chunk itself fails to load — distinct from "no QR code found" (1A-F49). */
export class QrDecoderLoadError extends Error {
  constructor(message: string) {
    super(message);
    this.name = 'QrDecoderLoadError';
  }
}

const DECODER_LOAD_CAMERA_MESSAGE =
  'The QR decoder could not load. Check your connection and try again, or upload a QR image instead.';

// Lane C (bundle-size gate): jsQR (130 KB) loads on demand — on
// the first decode, not at boot. The scanner chunk is separate
// from the send chunk; the camera loop and the image upload both
// go through decodeQrImageData, so one cached import covers both.
// 1A-F49: a failed chunk load used to be cached forever — the
// guarded promise resets the cache on rejection, so the next
// frame/upload retries the load.
let jsQRPromise: Promise<JsQR> | null = null;
function loadJsQR(): Promise<JsQR> {
  if (jsQRPromise === null) {
    jsQRPromise = import('jsqr')
      .then((module) => module.default)
      .catch(() => {
        jsQRPromise = null;
        throw new QrDecoderLoadError('The QR decoder could not be loaded.');
      });
  }
  return jsQRPromise;
}

interface QrScannerProps {
  /** Called exactly once, with the decoded QR payload. */
  onScan: (value: string) => void;
  onCancel: () => void;
}

/**
 * Decode raw RGBA pixels into a QR payload, or null when no code is
 * found. The camera loop and the image upload share this step.
 */
export async function decodeQrImageData(
  data: Uint8ClampedArray,
  width: number,
  height: number,
): Promise<string | null> {
  // Iter51: validate the frame before jsQR walks it, and cap
  // the payload handed on (a payment payload is far below
  // 8192; an overlong decode reads as no code, never a
  // truncated recipient).
  if (
    !Number.isInteger(width) ||
    !Number.isInteger(height) ||
    width <= 0 ||
    height <= 0 ||
    width > 8_192 ||
    height > 8_192 ||
    data.length < width * height * 4
  ) {
    return null;
  }
  const jsQR = await loadJsQR();
  const payload = jsQR(data, width, height)?.data ?? null;
  return payload !== null && payload.length > 8_192 ? null : payload;
}

/**
 * Decode a QR code from an image file (PNG/JPEG), for devices without a
 * camera — desktops, and the headless check. Returns null when the file
 * cannot be read, is not an image, or holds no QR code.
 */
// Iter22: an uploaded image is decoded at a capped size. A
// 20000x20000 PNG (a 389 KB file) used to allocate a native-size
// canvas and feed 400M pixels to jsQR — still no result after 12 s
// live. QR codes survive downscaling easily; 2048 px on the longest
// edge is generous for a screenshot or photo of a code.
export const QR_UPLOAD_MAX_BYTES = 20 * 1024 * 1024;
export const QR_DECODE_MAX_EDGE = 2048;

export function scaledQrDimensions(
  width: number,
  height: number,
  maxEdge: number = QR_DECODE_MAX_EDGE,
): { width: number; height: number } {
  // Iter51: non-finite or non-positive sizes have no decode.
  if (!Number.isFinite(width) || !Number.isFinite(height) || width <= 0 || height <= 0) {
    return { width: 0, height: 0 };
  }
  const edge = Number.isFinite(maxEdge) && maxEdge > 0 ? maxEdge : QR_DECODE_MAX_EDGE;
  const longest = Math.max(width, height);
  if (longest <= edge) return { width, height };
  const scale = edge / longest;
  return {
    width: Math.max(1, Math.round(width * scale)),
    height: Math.max(1, Math.round(height * scale)),
  };
}

export async function decodeQrImageFile(file: File): Promise<string | null> {
  // Iter51: enforce the upload cap in the decoder itself,
  // not only in the component caller.
  if (file.size > QR_UPLOAD_MAX_BYTES) return null;
  // 1A-F49: load the decoder first, outside the image-read try/catch,
  // so a chunk-load failure throws QrDecoderLoadError instead of being
  // misread as "no QR code found in that image" (the image may hold a
  // valid code — the decoder never loaded).
  await loadJsQR();
  try {
    if (typeof createImageBitmap === 'function') {
      const bitmap = await createImageBitmap(file);
      try {
        const scaled = scaledQrDimensions(bitmap.width, bitmap.height);
        const canvas = document.createElement('canvas');
        canvas.width = scaled.width;
        canvas.height = scaled.height;
        const ctx = canvas.getContext('2d');
        if (!ctx) return null;
        ctx.drawImage(bitmap, 0, 0, scaled.width, scaled.height);
        const image = ctx.getImageData(0, 0, canvas.width, canvas.height);
        return decodeQrImageData(image.data, image.width, image.height);
      } finally {
        bitmap.close();
      }
    }
    // Fallback for browsers without createImageBitmap.
    const url = URL.createObjectURL(file);
    try {
      const image = await new Promise<HTMLImageElement>((resolve, reject) => {
        const element = new Image();
        element.onload = () => resolve(element);
        element.onerror = () => reject(new Error('unreadable image'));
        element.src = url;
      });
      const scaled = scaledQrDimensions(
        image.naturalWidth,
        image.naturalHeight,
      );
      const canvas = document.createElement('canvas');
      canvas.width = scaled.width;
      canvas.height = scaled.height;
      const ctx = canvas.getContext('2d');
      if (!ctx) return null;
      ctx.drawImage(image, 0, 0, scaled.width, scaled.height);
      const pixels = ctx.getImageData(0, 0, canvas.width, canvas.height);
      return decodeQrImageData(pixels.data, pixels.width, pixels.height);
    } finally {
      URL.revokeObjectURL(url);
    }
  } catch {
    return null;
  }
}

/**
 * Camera failure, in the user's words, always pointing at the
 * image-upload fallback — the scanner must never be a dead end.
 * A permission denial names the denial; a missing camera names that;
 * anything else falls back to the generic wording.
 */
function cameraErrorMessage(error: unknown): string {
  if (error instanceof DOMException && error.name === 'NotAllowedError') {
    return 'Camera access was denied. Allow the camera, or upload a QR image instead.';
  }
  if (error instanceof DOMException && error.name === 'NotFoundError') {
    return 'No camera was found on this device. Upload a QR image instead.';
  }
  return 'Camera access was denied or is unavailable. Upload a QR image instead.';
}

/**
 * Browser camera QR scanner, wired into the send flow (send.tsx scan
 * buttons on the chain step and the details step; the decoded value
 * fills the recipient and prefills the whole payment for a
 * payment-request URI or a Bawa send link). Follows the BlueWallet
 * ScanQRCode contract: a decoded value and a cancel action. Decodes at
 * ~10 fps from the camera frame via an off-screen canvas and jsQR.
 * When the camera cannot start, the panel stays open with the failure
 * note and an image-upload fallback instead of closing — a desktop
 * without a camera can still scan from a file. The rear camera is
 * tried first; when the device cannot satisfy that constraint the
 * scanner retries once with any camera (Lane 7: a single attempt was
 * a silent dead end on devices with no rear camera).
 *
 * Send-fix Lane A (2026-11-29): the viewfinder is a framed scan
 * window, not a full-width slab. The camera feed sits in a capped
 * square (280 px max, centred) with a dimmed surround, white corner
 * brackets and the guidance line inside the frame — the framing the
 * wallet repos use (BlueWallet CameraScreen: camera + controls, no
 * bare feed; our Android QrCodeScanner: a centred 240 dp rounded
 * framing box + "Point the camera at a QR code" under it). When the
 * camera is unavailable there is no video element at all — a paper
 * "Camera unavailable" panel with the failure note and the image
 * upload as the primary action (BlueWallet: denied → no camera view,
 * permission note + image/file import + Cancel; Android: denied →
 * centred message panel, no preview). Before this fix the video was
 * a full-width 16:9 box that rendered as a huge black rectangle
 * whenever no feed was showing, and it dominated the screen.
 */
export function QrScanner({ onScan, onCancel }: QrScannerProps) {
  // Escape closes the scanner like every other dialog/picker.
  useEffect(() => {
    const onKey = (event: KeyboardEvent) => {
      if (event.key === 'Escape') onCancel();
    };
    document.addEventListener('keydown', onKey);
    return () => document.removeEventListener('keydown', onKey);
  }, [onCancel]);
  const videoRef = useRef<HTMLVideoElement>(null);
  const canvasRef = useRef<HTMLCanvasElement>(null);
  const scannedRef = useRef(false);
  const streamRef = useRef<MediaStream | null>(null);
  const callbacksRef = useRef({ onScan });
  callbacksRef.current = { onScan };
  const [scanned, setScanned] = useState(false);
  const [cameraMessage, setCameraMessage] = useState<string | null>(null);
  const [uploadMessage, setUploadMessage] = useState<string | null>(null);
  // Iter70: torch where the camera track supports it (poor
  // light), and a short vibration on decode — the user watches
  // the code, not the screen.
  const [torchAvailable, setTorchAvailable] = useState(false);
  const [torchOn, setTorchOn] = useState(false);
  const videoTrackRef = useRef<MediaStreamTrack | null>(null);

  function vibrateOnScan(): void {
    try {
      navigator.vibrate?.(60);
    } catch {
      // Haptics are a courtesy, never a failure.
    }
  }

  async function toggleTorch(): Promise<void> {
    const track = videoTrackRef.current;
    if (!track) return;
    const next = !torchOn;
    try {
      await track.applyConstraints({
        advanced: [{ torch: next } as MediaTrackConstraintSet],
      });
      setTorchOn(next);
    } catch {
      setTorchAvailable(false);
      setTorchOn(false);
    }
  }

  // Stop the camera stream (L-19): a successful scan must release
  // the camera at once instead of leaving it on until the panel
  // unmounts. The decode loop and the image upload both end here.
  function stopCameraStream(): void {
    streamRef.current?.getTracks().forEach((track) => track.stop());
    streamRef.current = null;
  }

  useEffect(() => {
    let stream: MediaStream | null = null;
    let raf = 0;
    let lastRun = 0;
    let cancelled = false;

    async function start() {
      if (!navigator.mediaDevices?.getUserMedia) {
        setCameraMessage(
          'Camera is not available in this browser. Upload a QR image instead.',
        );
        return;
      }
      try {
        stream = await navigator.mediaDevices.getUserMedia({
          video: { facingMode: 'environment' },
        });
      } catch (error) {
        // The rear camera is not available on this device, or the
        // constraint cannot be satisfied — retry once with any camera
        // before giving up. A permission denial is not retried.
        if (
          error instanceof DOMException &&
          (error.name === 'OverconstrainedError' ||
            error.name === 'NotFoundError')
        ) {
          try {
            stream = await navigator.mediaDevices.getUserMedia({
              video: true,
            });
          } catch (retryError) {
            setCameraMessage(cameraErrorMessage(retryError));
            return;
          }
        } else {
          setCameraMessage(cameraErrorMessage(error));
          return;
        }
      }
      const video = videoRef.current;
      if (!video || cancelled) {
        // No preview will ever play for this stream: stop it here
        // instead of leaving the camera on until the panel unmounts.
        stream?.getTracks().forEach((track) => track.stop());
        return;
      }
      streamRef.current = stream;
      const videoTrack = stream.getVideoTracks?.()[0] ?? null;
      videoTrackRef.current = videoTrack;
      try {
        const capabilities = videoTrack?.getCapabilities?.() as
          | (MediaTrackCapabilities & { torch?: boolean })
          | undefined;
        if (capabilities?.torch) setTorchAvailable(true);
      } catch {
        // No capability report: no torch button.
      }
      video.srcObject = stream;
      try {
        await video.play();
      } catch {
        if (cancelled) return;
        // The camera started but the preview could not play — without a
        // playing video the decode loop sees no frames (videoWidth stays
        // 0), so say so instead of waiting silently.
        setCameraMessage(
          'The camera preview could not start. Upload a QR image instead.',
        );
        // The stream is live but no preview will ever play: stop it here
        // instead of leaving the camera on until the panel unmounts
        // (Lane B L20).
        stopCameraStream();
        return;
      }

      const loop = (now: number) => {
        if (cancelled || scannedRef.current) return;
        raf = requestAnimationFrame(loop);
        if (now - lastRun < 100) return; // ~10 fps
        lastRun = now;
        const canvas = canvasRef.current;
        if (!video.videoWidth || !video.videoHeight || !canvas) return;
        // Iter51: decode at the upload path's capped edge; a
        // native 4K frame fed to jsQR 10x a second is the
        // jank the upload cap already avoided.
        const scaled = scaledQrDimensions(video.videoWidth, video.videoHeight);
        canvas.width = scaled.width;
        canvas.height = scaled.height;
        const ctx = canvas.getContext('2d');
        if (!ctx) return;
        ctx.drawImage(video, 0, 0, canvas.width, canvas.height);
        const image = ctx.getImageData(0, 0, canvas.width, canvas.height);
        // The decoder loads on demand (see loadJsQR above); the
        // scan callback fires when it resolves, guarded by the
        // same flags.
        void decodeQrImageData(image.data, image.width, image.height).then(
          (code) => {
            // 1A-F49: a decode that resolves clears the decoder-load
            // message — the chunk loaded after all.
            setCameraMessage((current) =>
              current === DECODER_LOAD_CAMERA_MESSAGE ? null : current,
            );
            if (cancelled || scannedRef.current || !code) return;
            scannedRef.current = true;
            setScanned(true);
            // Scan succeeded: release the camera now (L-19) — the
            // loop stops on its own via scannedRef, but the stream
            // would otherwise stay live until the panel unmounts.
            stopCameraStream();
            vibrateOnScan();
            callbacksRef.current.onScan(code);
          },
          (error) => {
            // 1A-F49: a decoder-load failure is surfaced distinctly
            // (and the next frame retries the load — see loadJsQR),
            // instead of an unhandled rejection that silently never scans.
            if (error instanceof QrDecoderLoadError) {
              setCameraMessage(DECODER_LOAD_CAMERA_MESSAGE);
            }
          },
        );
      };
      raf = requestAnimationFrame(loop);
    }

    void start();
    return () => {
      cancelled = true;
      cancelAnimationFrame(raf);
      stopCameraStream();
    };
  }, []);

  async function handleUpload(file: File | undefined): Promise<void> {
    if (!file || scannedRef.current) return;
    setUploadMessage(null);
    // Iter22: distinct copy for an oversized file, not "no QR code".
    if (file.size > QR_UPLOAD_MAX_BYTES) {
      setUploadMessage(
        'That image is too large to scan. Use a smaller image.',
      );
      return;
    }
    let value: string | null;
    try {
      value = await decodeQrImageFile(file);
    } catch (error) {
      // 1A-F49: a decoder-load failure is not "no QR code found" —
      // say so distinctly. decodeQrImageFile only throws the load
      // error; anything else is rethrown, never mislabelled.
      if (error instanceof QrDecoderLoadError) {
        setUploadMessage(
          'The QR decoder could not load. Check your connection and try again.',
        );
        return;
      }
      throw error;
    }
    if (scannedRef.current) return;
    if (value) {
      scannedRef.current = true;
      setScanned(true);
      // A scan from an uploaded image also releases the camera (L-19):
      // the panel stays open with the result, and the stream would
      // otherwise stay live behind it.
      stopCameraStream();
      vibrateOnScan();
      callbacksRef.current.onScan(value);
    } else {
      setUploadMessage('No QR code found in that image. Try another image.');
    }
  }

  const uploadControl = (
    <label>
      Upload a QR image
      <input
        type="file"
        accept="image/*"
        className="hidden"
        onChange={(event) => {
          // Reset the input so re-selecting the same file after a failed
          // decode fires onChange again (Lane B C1).
          const file = event.target.files?.[0];
          event.currentTarget.value = '';
          void handleUpload(file);
        }}
      />
    </label>
  );

  if (cameraMessage !== null) {
    // Camera unavailable — no <video> at all, so there is no black
    // void: a paper panel naming the problem, with the image upload
    // as the primary action and Cancel beside it.
    return (
      <div className="space-y-4">
        <div
          data-testid="qr-scanner-unavailable"
          className="space-y-4 rounded-flat-lg border border-ink bg-paper p-4"
        >
          <p className="text-base font-semibold text-ink">
            Camera unavailable
          </p>
          <p role="status" className="text-base text-ink">
            {cameraMessage}
          </p>
          <div className="flex flex-wrap gap-3">
            <Button type="button" variant="primary" asChild>
              {uploadControl}
            </Button>
            <Button type="button" variant="secondary" onClick={onCancel}>
              Cancel
            </Button>
          </div>
          {uploadMessage && (
            <p role="alert" className="text-base text-error">
              {uploadMessage}
            </p>
          )}
        </div>
      </div>
    );
  }

  return (
    <div className="space-y-4">
      {/* Send-fix Lane A: the viewfinder is a capped square scan
          window (280 px max, centred), not a full-width 16:9 slab —
          the old shape rendered as a huge black rectangle whenever
          no feed was showing, and dominated the screen even with a
          feed. The feed fills the square (object-cover); decoding
          still reads the full camera frame, so the smaller display
          size costs nothing. The dimmed surround + white corner
          brackets mark where to hold the code, and the guidance line
          sits under the frame. */}
      <div
        data-testid="qr-scan-frame"
        className="relative mx-auto aspect-square w-full max-w-[280px] overflow-hidden rounded-flat-lg bg-ink"
      >
        <video
          ref={videoRef}
          playsInline
          muted
          className="absolute inset-0 h-full w-full object-cover"
          aria-label="Camera preview"
        />
        <div aria-hidden="true" className="pointer-events-none absolute inset-0">
          <div className="absolute inset-x-0 top-0 h-[12%] bg-ink/60" />
          <div className="absolute inset-x-0 bottom-0 h-[12%] bg-ink/60" />
          <div className="absolute bottom-[12%] left-0 top-[12%] w-[12%] bg-ink/60" />
          <div className="absolute bottom-[12%] right-0 top-[12%] w-[12%] bg-ink/60" />
          <span
            data-testid="scan-corner"
            className="absolute left-[12%] top-[12%] h-7 w-7 border-l-4 border-t-4 border-white"
          />
          <span
            data-testid="scan-corner"
            className="absolute right-[12%] top-[12%] h-7 w-7 border-r-4 border-t-4 border-white"
          />
          <span
            data-testid="scan-corner"
            className="absolute bottom-[12%] left-[12%] h-7 w-7 border-b-4 border-l-4 border-white"
          />
          <span
            data-testid="scan-corner"
            className="absolute bottom-[12%] right-[12%] h-7 w-7 border-b-4 border-r-4 border-white"
          />
        </div>
      </div>
      {/* Guidance sits under the frame, not inside it — the in-frame
          pill overlapped the bottom corner brackets. */}
      <p role="status" className="text-center text-base text-ink">
        {scanned ? 'Code scanned.' : 'Point the camera at a QR code…'}
      </p>
      <canvas ref={canvasRef} className="hidden" aria-hidden="true" />
      <div className="flex flex-wrap gap-3">
        <Button type="button" variant="secondary" onClick={onCancel}>
          Cancel
        </Button>
        {torchAvailable && (
          <Button
            type="button"
            variant="secondary"
            aria-pressed={torchOn}
            onClick={() => void toggleTorch()}
          >
            {torchOn ? 'Torch off' : 'Torch on'}
          </Button>
        )}
        <Button type="button" variant="secondary" asChild>
          {uploadControl}
        </Button>
      </div>
      {uploadMessage && (
        <p role="alert" className="text-base text-error">
          {uploadMessage}
        </p>
      )}
    </div>
  );
}
