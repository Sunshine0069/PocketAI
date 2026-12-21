"""Render original wordless vocal samples. Run from project root with Python 3."""
from math import sin, cos, exp, pi, tanh
from pathlib import Path
from random import Random
from struct import pack

OUT = Path('app/src/main/assets/humming')
RATE = 24000
PITCH = [57, 60, 62, 64, 67, 69, 72]
# Scale indices and durations in eighth notes. A bar line leaves room for breath.
SCORES = {
    'sweet': (0.27, '32 41 51 42 22 12 21 31 44 | 51 41 32 22 31 21 14'),
    'bright': (0.21, '11 31 42 41 51 42 32 21 31 14 | 31 41 52 61 51 42 21 31 22 14'),
    'gentle': (0.34, '12 23 31 44 32 24 | 32 41 51 42 33 21 16'),
    'sleep': (0.43, '44 32 24 12 34 22 | 14 02 12 22 16'),
    'playful': (0.23, '31 21 12 31 21 12 41 51 42 33 | 21 31 42 51 61 52 31 21 14'),
}

def voice(midi, seconds, previous=None, vowel=False):
    rng = Random(midi * 100 + int(seconds * 100))
    f = 440 * 2 ** ((midi - 69) / 12)
    def weight(h):
        hz = h * f
        peaks = [(300,160,1.1),(1040,180,.55),(2320,270,.35),(3400,350,.14)]
        if vowel:
            peaks = [(530,180,1.2),(1260,230,.9),(2810,300,.65),(3650,360,.33)]
        return (.16 + sum(g * exp(-.5*((hz-c)/w)**2) for c,w,g in peaks)) / h**.92
    amps = [weight(h) for h in range(1, 18)]
    table = [sum(a * sin(2*pi*k*h/1024 - .23*h*h) for h,a in enumerate(amps,1))
             / sum(amps) for k in range(1024)]
    phase, air = 0., 0.
    slide = -.85 if previous is None else (previous - midi)*.74
    for i in range(round(seconds * RATE)):
        t = i / RATE
        bend = slide * exp(-t/.036) + .21 * sin(2*pi*5.1*t) * min(1,t*2.7)
        bend += .04*sin(t*39) - .36*exp((t-seconds)/.05)
        phase = (phase + f * 2**(bend/12) / RATE) % 1
        air = .76*air + rng.uniform(-1,1)*.24
        level = min(1,t/.044,(seconds-t)/.085)
        env = (.5-.5*cos(pi*level))*(.90+.08*sin(15*t)+.02*sin(27*t))
        yield env * (table[int(phase*1024)] + air*(.014+.08*exp(-t/.05)))

def save(name, audio):
    (OUT/(name+'.pcm')).write_bytes(b''.join(pack('<h',round(21000*tanh(v*1.08))) for v in audio))

def render():
    OUT.mkdir(parents=True, exist_ok=True)
    for i,note in enumerate(PITCH):
        save('tone'+str(i),voice(note,1.6))
    for name,(unit,score) in SCORES.items():
        samples, previous = [], None
        for j,item in enumerate(score.split()):
            if item == '|':
                samples.extend([0.] * round(unit*RATE))
                previous = None
                continue
            note = PITCH[int(item[0])]
            samples.extend(voice(note,unit*int(item[1]),previous,
                name in ('bright','playful','sweet') and j%5 in (1,2)))
            previous = note
        samples.extend([0.] * 8400)
        for lag,gain in [(907,.10),(1481,.08),(2269,.06),(3677,.04)]:
            for i in range(lag,len(samples)):
                samples[i] += gain*samples[i-lag]
        save(name,samples)

if __name__ == '__main__':
    render()
