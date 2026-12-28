#!/usr/bin/env bash
# make-files.sh: makes the spike's Ogg Opus test files in work/ (outside git) from generated signals and from
# /usr/share/sounds/alsa/Front_Center.wav (a spoken test phrase of alsa-utils). Uses ffmpeg with libopus
# (the host's; the toolbox container has none). Run on the host: no system package is installed.
set -euo pipefail
cd "$(dirname "$0")"
mkdir -p work
cd work
ff() { ffmpeg -hide_banner -loglevel error -y "$@"; }

# Signals (48 kHz, 24 s): a stereo sweep (left rising, right falling), a "chord" with noise and a
# decaying beat (music-like), a mono sweep.
ff -f lavfi -i "aevalsrc=0.5*sin(2*PI*(100*t+(8000-100)/(2*24)*t*t))|0.5*sin(2*PI*(8000*t-(8000-100)/(2*24)*t*t)):s=48000:d=24" -c:a pcm_s16le sweep-stereo.wav
ff -f lavfi -i "aevalsrc=0.15*sin(2*PI*220*t)+0.12*sin(2*PI*277.18*t)+0.1*sin(2*PI*329.63*t)+0.3*exp(-10*mod(t\,0.5))*sin(2*PI*80*t)|0.15*sin(2*PI*220.5*t)+0.12*sin(2*PI*277.5*t)+0.1*sin(2*PI*330*t)+0.3*exp(-10*mod(t\,0.5))*sin(2*PI*80*t):s=48000:d=24" -f lavfi -i "anoisesrc=d=24:c=pink:r=48000:a=0.04" -filter_complex "[0][1]amix=inputs=2:duration=first:normalize=0,aformat=channel_layouts=stereo" -c:a pcm_s16le chord-noise-stereo.wav
ff -f lavfi -i "aevalsrc=0.5*sin(2*PI*(100*t+(8000-100)/(2*24)*t*t)):s=48000:d=24" -c:a pcm_s16le sweep-mono.wav
ff -stream_loop 9 -i /usr/share/sounds/alsa/Front_Center.wav -af "aformat=sample_rates=48000:channel_layouts=mono" -c:a pcm_s16le speech-mono.wav
# 5.1 (mapping family 1): six different sines
ff -f lavfi -i "aevalsrc=0.3*sin(2*PI*200*t)|0.3*sin(2*PI*300*t)|0.3*sin(2*PI*400*t)|0.3*sin(2*PI*50*t)|0.3*sin(2*PI*600*t)|0.3*sin(2*PI*700*t):s=48000:d=10:c=5.1" -c:a pcm_s16le six.wav
# an odd length (not a multiple of any frame size) and a very short one
ff -f lavfi -i "aevalsrc=0.4*sin(2*PI*440*t)|0.4*sin(2*PI*660*t):s=48000:d=10.0137" -c:a pcm_s16le odd.wav
ff -f lavfi -i "aevalsrc=0.4*sin(2*PI*440*t):s=48000:d=0.05" -c:a pcm_s16le tiny.wav

enc() { out=$1; shift; ff "$@" -c:a libopus "$out"; }
enc sweep-stereo-128-audio.opus -i sweep-stereo.wav -b:a 128k -application audio
enc sweep-stereo-24-voip.opus -i sweep-stereo.wav -b:a 24k -application voip
enc chord-stereo-96-audio.opus -i chord-noise-stereo.wav -b:a 96k -application audio
enc chord-stereo-192-audio.opus -i chord-noise-stereo.wav -b:a 192k -application audio
enc chord-stereo-64-20ms.opus -i chord-noise-stereo.wav -b:a 64k -frame_duration 20
enc chord-stereo-64-60ms.opus -i chord-noise-stereo.wav -b:a 64k -frame_duration 60
enc chord-stereo-64-2p5ms.opus -i chord-noise-stereo.wav -b:a 64k -frame_duration 2.5
enc chord-stereo-48-10ms-lowdelay.opus -i chord-noise-stereo.wav -b:a 48k -frame_duration 10 -application lowdelay
enc chord-stereo-64-vbrOff.opus -i chord-noise-stereo.wav -b:a 64k -vbr off
enc sweep-mono-64-audio.opus -i sweep-mono.wav -b:a 64k -application audio
enc speech-mono-16-voip.opus -i speech-mono.wav -b:a 16k -application voip
enc speech-mono-32-voip-16k.opus -i speech-mono.wav -ar 16000 -b:a 32k -application voip
enc speech-mono-12-8k.opus -i speech-mono.wav -ar 8000 -b:a 12k -application voip
enc six-5p1-256.opus -i six.wav -b:a 256k
enc odd-stereo-96.opus -i odd.wav -b:a 96k
enc tiny-mono-32.opus -i tiny.wav -b:a 32k
