import os
import shutil
import tempfile
from yt_dlp.postprocessor.ffmpeg import FFmpegPostProcessor

class BurnSubsPP(FFmpegPostProcessor):
    def __init__(self, downloader=None, preset=None):
        super().__init__(downloader)
        self.preset = preset

    def run(self, info):
        subs = info.get('requested_subtitles') or {}

        # Find subtitle language key and filepath
        sub_info = next(((lang, s.get('filepath')) for lang, s in subs.items() if s.get('filepath')), None)

        if not sub_info or not sub_info[1]:
            self.to_screen('No subtitle file found; skipping burn-in')
            return [], info

        lang, sub_path = sub_info
        path = info['filepath']

        self.to_screen(f'Found subtitles [{lang}]: {os.path.basename(sub_path)}')
        self.to_screen(f'Burning subtitles into {os.path.basename(path)}...')

        # 1H-F14: the temp output must use the input's own container.
        # The old hardcoded `{path}.burn.mp4` temp was os.replace'd
        # over the original on success, so a non-MP4 input (e.g. .mkv)
        # was destroyed and replaced with MP4 data. Never replace the
        # original with data in a different container. When the
        # container cannot be derived from the input, skip the burn-in
        # and leave the original intact.
        _, ext = os.path.splitext(path)
        if not ext:
            self.to_screen('Cannot determine container for subtitle burn-in; skipping burn-in')
            return [], info

        temp_out = f'{path}.burn{ext.lower()}'

        # FIX: Create a clean temp subtitle copy to avoid single-quote & special char path issues
        with tempfile.TemporaryDirectory() as temp_dir:
            temp_sub = os.path.join(temp_dir, 'sub.srt')
            shutil.copy2(sub_path, temp_sub)

            # Escape paths for FFmpeg filter graph
            esc_sub = temp_sub.replace('\\', '/').replace(':', r'\:').replace("'", r"\'")

            # Basic filter string; drop fixed /system/fonts to avoid Android OS permission crashes
            vf_filter = f"subtitles='{esc_sub}'"
            opts = ['-vf', vf_filter, '-c:v', 'libx264']

            if self.preset and str(self.preset).strip():
                opts.extend(['-preset', str(self.preset).strip()])

            opts.extend(['-crf', '20', '-c:a', 'copy'])

            # DA-178: if ffmpeg fails, the {path}.burn<ext> temp output
            # used to be left behind — remove it on the failure path
            # (os.replace below only runs on success).
            try:
                self.run_ffmpeg_multiple_files([path], temp_out, opts)
            except Exception:
                if os.path.exists(temp_out):
                    os.remove(temp_out)
                raise

        os.replace(temp_out, path)
        info['filepath'] = path

        self.to_screen('Successfully completed subtitle burn-in.')
        return [], info