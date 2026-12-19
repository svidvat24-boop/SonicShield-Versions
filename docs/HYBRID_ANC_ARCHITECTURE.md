# SonicShield 2.0 — Hardware Hybrid ANC Architecture Specification

## 1. Why Android Host Audio Cannot Achieve Broadband Acoustic Phase Cancellation
Broadband Active Noise Cancellation (20 Hz – 1.5 kHz) requires destructive acoustic superposition at the listener's eardrum:

$$y_{\text{anti}}(t) = -n_{\text{ear}}(t)$$

At frequency $f = 1000\text{ Hz}$, a $180^\circ$ phase window is $500\ \mu\text{s}$, and maintaining $\ge 15\text{ dB}$ attenuation demands total electrical + converter + DSP group delay under $\sim 20\text{–}60\ \mu\text{s}$ (coupled with causality headroom between the outer reference microphone and the earcup driver).

By contrast, any host Android application—even with native C++ AAudio `LOW_LATENCY` + `EXCLUSIVE` sharing—operates behind:
1. Audio HAL DMA burst buffering ($2 \times 96\text{ to }192$ frames $\approx 4\text{–}10\text{ ms}$).
2. USB isochronous / 3.5mm codec serialization & kernel scheduling jitter.
3. No physical internal earcup error microphone in ordinary consumer headphones.

Therefore:
- **Android Host Software** is ideal for spectral analysis, calibration probes, adaptive listening EQ, and **narrowband stationary tone tracking** (where signal periodicity removes strict causal group-delay constraints).
- **Dedicated Earcup Hardware** is mandatory for true broadband hybrid ANC.

---

## 2. Target Hybrid ANC Headphone Hardware Architecture

```
  [External Reference Mic x_ref(n)] (Feedforward, outer earcup shell)
                |
        [Low-Latency ADC (< 5 us)]
                |
                v
     +-----------------------+
     |   Delayless Subband   |---> [Multi-Ref FxLMS W_ff(z)] --+
     |     Filter Bank       |                                  |
     +-----------------------+                                  v
                                                             ( + ) ---> [Zero-Order Hold / Sigma-Delta DAC] ---> [Headphone Driver]
  [Internal Error Mic e(n)] (Feedback, inside earcup cavity)    ^                                                          |
                |                                               |                                                          | Acoustic Secondary Path S(z)
        [Low-Latency ADC] ---> [Feedback Controller H_fb(z)] ---+                                                          v
                |                                                                                                   ( Eardrum Summing Junction )
                +------------> Residual Error e(n) feeds S_hat(z) filtered-x gradient updates
```

### 2.1 Sensor Topology (Two Microphones per Earcup)
1. **Feedforward Reference Microphone (External)**: Mounted on the outer shell facing ambient noise; captures primary noise $x(n)$ prior to passive earcup shell attenuation, providing causal acoustic lookahead.
2. **Feedback Error Microphone (Internal)**: Mounted inside the acoustic cavity close to the speaker diaphragm / ear canal entrance; directly measures residual pressure $e(n) = d(n) + S(z) * y(n)$ after passive isolation + active anti-noise summation.

### 2.2 Signal Processing & Control Topology
- **Feedforward Multi-Reference FxLMS**: Compensates the measured electro-acoustic secondary path $S(z)$ (DAC $\rightarrow$ driver $\rightarrow$ cavity $\rightarrow$ error mic) via $\hat{S}(z)$ and updates adaptive FIR weights using filtered reference $x'(n) = \hat{S}(z) * x(n)$.
- **Feedback Controller ($H_{\text{fb}}(z)$)**: Suppresses low-frequency earcup cavity resonances and stationary noise missed by the outer feedforward mic (typically $< 300\text{ Hz}$ phase-compensated IIR/biquad cascade).
- **Delayless Subband Adaptive Filtering (DSAF)**: Computes adaptive weight updates in subbands for $O(\log N)$ efficiency while applying fullband weights via FFT/IFFT folding—eliminating analysis-synthesis block latency.
- **Secondary-Path Estimation ($\hat{S}(z)$)**:
  - *Offline Factory/Calibration ID*: Low-level shaped noise or chirp excitation drives speaker $\rightarrow$ error mic to fit $\hat{S}(z)$ before active control engages.
  - *Online Perturbation Tracking*: Low-amplitude auxiliary injection updates $\hat{S}(z)$ continuously as headphone fit, glasses, or earseal leakage changes.

### 2.3 Local Embedded Hardware Requirements
- **Converter Latency**: Direct-coupled Sigma-Delta or SAR audio ADCs/DACs running at $96\text{–}384\text{ kHz}$ with zero OS decimation queues ($< 15\ \mu\text{s}$ analog-to-analog group delay).
- **Dedicated Local ANC DSP / Co-Processor**: Deterministic fixed-point / hardware MAC pipeline physically inside the headphone assembly, coupled over short I2S/PDM lines rather than USB or Bluetooth packets.
- **Host App Companion Role**: Android app connects over USB-C / BLE Control Profile purely to inspect telemetry, adjust listening EQ profiles, calibrate secondary-path targets, and monitor acoustic floor metrics—never carrying the broadband anti-noise audio sample loop over the OS audio HAL.
