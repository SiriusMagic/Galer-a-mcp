#!/usr/bin/env python3
"""Rehace el modelo de Búsqueda de Galería desde los originales. Solo hace falta para cambiarlo: el que se publica se saca con saca.sh.

    pip install onnx==1.24.0 onnxruntime==1.32.0 numpy==2.5.5 pillow==13.0.0 pyarrow==27.0.0 tokenizers==0.22.2 wordfreq==3.1.1
    python3 hacer.py <carpeta de trabajo>        (baja 1,7 GB y usa unos 6 GB de memoria)

Parte de SigLIP 2 base patch32-256 (Google, Apache 2.0) y lo pasa de 1.500 a 96 MB:
- vocabulario: de 256.000 trozos a los 48.186 que usan 50.000 palabras españolas y 15.000 inglesas;
- pesos: enteros de 8 bits con un paso ancho por columna, así casi todos son pequeños y el deflate los deja en unos 3,5 bits;
- lo que se pierde de media al redondear se suma al término independiente (se mide con 125 fotos y 300 frases de XM3600, CC-BY 4.0);
- cinco capas con valores enormes se calculan con decimales: en 8 bits estropeaban el resultado.
"""
import hashlib, io, os, re, struct, sys, urllib.request, zlib
import json

import numpy as np
import onnx
import onnxruntime as ort
import pyarrow.parquet as pq
from onnx import helper, numpy_helper as H
from PIL import Image
from tokenizers import Tokenizer
from wordfreq import top_n_list

M = "https://huggingface.co/onnx-community/siglip2-base-patch32-256-ONNX/resolve/main/"
X = "https://huggingface.co/datasets/floschne/xm3600_1k/resolve/main/data/"
BAJAR = {
    "vision.onnx": (M + "onnx/vision_model.onnx", "0ddb7507cfcb54c2cd503029949add9dc6586de67164bb69c2c09588cdcc9719"),
    "texto.onnx": (M + "onnx/text_model.onnx", "e8950ceb970ea302be3559055df99af8a1c5e1bf5a25e34d4ed0069340a3c8aa"),
    "partidor.json": (M + "tokenizer.json", "cb9140fae3ac5122c972d37adf83e1248471a38147ad76f8215c8872c6fd8322"),
    "es.parquet": (X + "es-00000-of-00001.parquet", "78b242b0329aa4a542fba83260bf9e54be3511f05218fdd419e42c150fa7f51e"),
    "en.parquet": (X + "en-00000-of-00001.parquet", "c2b490cc1bdbd31bfe996b1ce99ef52d8e883fa8fba1a3669199c56423afe941"),
}
AQUI = os.path.dirname(os.path.abspath(__file__))
PASO, PASO_VOZ, PASO_SUELTO = .37, .55, .25  # en desviaciones típicas de cada columna (o fila)
CON_DECIMALES = {"foto": ("layers.5/mlp/fc2", "layers.9/mlp/fc2", "layers.10/mlp/fc2"), "texto": ("layers.0/mlp/fc2", "layers.1/mlp/fc2")}


def baja(carpeta):
    os.makedirs(carpeta, exist_ok=True)
    for n, (de, huella) in BAJAR.items():
        f = os.path.join(carpeta, n)
        if not os.path.exists(f): urllib.request.urlretrieve(de, f)
        with open(f, "rb") as a:
            if hashlib.file_digest(a, "sha256").hexdigest() != huella: sys.exit(f"{n}: no es el archivo esperado")


class Voz:
    """El partidor original y el recorte de su vocabulario."""

    def __init__(self, archivo):
        self.tk = Tokenizer.from_file(archivo)
        with open(archivo) as f: j = json.load(f)["model"]
        self.V, self.uniones = j["vocab"], [tuple(u) for u in j["merges"]]
        self.nombre = {i: t for t, i in self.V.items()}
        usa = {0, 1, 2, 3, self.V["▁"]} | {i for t, i in self.V.items() if re.match(r"^<0x..>$", t)}
        letras = "abcdefghijklmnopqrstuvwxyzáéíóúüñàèìòùâêîôûãõçäëïö0123456789.,;:!?¿¡'\"()-/&%+$€#@*=_ °ªº"
        usa |= {self.V[c] for c in letras if c in self.V}
        for lengua, n in (("es", 50000), ("en", 15000)):
            for w in top_n_list(lengua, n):
                if re.fullmatch(r"[a-záéíóúüñç'\-0-9.]+", w): usa |= set(self.ids(w)) | set(self.ids("un " + w))
        self.usa = np.array(sorted(usa))

    def ids(self, frase):
        e = self.tk.encode(frase)
        return [i for i, a in zip(e.ids, e.attention_mask) if a]

    def guarda(self, archivo):
        """`LBV1`: trozos propios, trozos «de paso» (para unir en el mismo orden que el original), en qué se parten, y las uniones."""
        usa, padres, orden, paso = set(self.usa.tolist()), {}, {}, set()
        for r, u in enumerate(self.uniones): padres.setdefault(u[0] + u[1], u); orden.setdefault(u, r)

        def une(t):
            s = list(t)
            while c := [(orden[p], i) for i, p in enumerate(zip(s, s[1:])) if p in orden]:
                i = min(c)[1]
                s[i:i + 2] = [s[i] + s[i + 1]]
                if self.V[s[i]] not in usa: paso.add(s[i])
        for i in self.usa:
            t = self.nombre[int(i)]
            if t[0] != "<" and len(t) > 1: une(t)
        cola = list(paso)
        while cola:
            for z in padres.get(cola.pop(), ()):
                if self.V[z] not in usa and len(z) > 1 and z not in paso: paso.add(z); cola.append(z)
        paso = sorted((t for t in paso if len(t) > 1), key=lambda t: (len(t), t))
        T = [self.nombre[int(i)] for i in self.usa] + paso
        N = {t: k for k, t in enumerate(T)}
        o = bytearray(b"LBV1") + struct.pack("<2H", len(self.usa), len(T))
        for t in T: b = t.encode(); o += bytes([len(b)]) + b
        for t in paso: o += struct.pack("<2H", *(N.get(x, 3) for x in padres[t]))
        m = [(N[a], N[b], N[a + b]) for a, b in self.uniones if a in N and b in N and a + b in N]
        o += struct.pack("<I", len(m)) + b"".join(struct.pack("<3H", *x) for x in m)
        with open(archivo, "wb") as f: f.write(o)


def medias(origen, entradas, tmp):
    """La media de lo que entra en cada MatMul con pesos."""
    m = onnx.load(origen); g = m.graph; pesos = {i.name for i in g.initializer}
    xs = sorted({n.input[0] for n in g.node if n.op_type == "MatMul" and n.input[1] in pesos})
    for x in xs: g.node.append(helper.make_node("ReduceMean", [x], [x + "_m"], axes=[0, 1], keepdims=0))
    del g.output[:]; g.output.extend([onnx.ValueInfoProto(name=x + "_m") for x in xs]); onnx.save(m, tmp); del m
    o = ort.SessionOptions(); s = ort.InferenceSession(tmp, o, providers=["CPUExecutionProvider"]); os.remove(tmp)
    r = [s.run(None, e) for e in entradas]
    return {x: np.mean([y[i] for y in r], 0) for i, x in enumerate(xs)}


def cuant(W, paso, eje):
    """Enteros de 8 bits y su paso por columna (eje 1) o por fila (eje 0)."""
    otro = 1 - eje
    s = np.maximum(paso * np.sqrt((W ** 2).mean(otro, keepdims=True)), abs(W).max(otro, keepdims=True) / 127)
    return np.clip(np.round(W / s), -127, 127).astype(np.int8), s.astype(np.float32)


def reduce(origen, destino, cual, med, usa):
    m = onnx.load(origen); g = m.graph; W0 = {i.name: H.to_array(i) for i in g.initializer}; nodo = helper.make_node
    voz = next((n for n in W0 if "token_embedding" in n), None)
    if voz: W0[voz] = W0[voz][usa]
    sigue = {}
    for x in g.node:
        for i in x.input: sigue.setdefault(i, []).append(x)
    nuevos, fuera, add, visto = [], set(), {}, set()
    def pon(n, a): add[n] = H.from_array(a, n)
    for x in g.node:
        w = x.input[1] if len(x.input) > 1 else ""
        if x.op_type == "MatMul" and w in W0 and W0[w].ndim == 2 and W0[w].size > 100000:
            W, e, o = W0[w], x.input[0], x.output[0]; q, s = cuant(W, PASO, 1); pon(w + "_q", q); pon(w + "_s", s.reshape(-1)); fuera.add(w)
            a = sigue[o]
            if len(a) == 1 and a[0].op_type == "Add":
                for b in [k for k in a[0].input if k in W0][:1]: pon(b, (W0[b] + med[e] @ (W - q * s)).astype(np.float32)); fuera.add(b)
            if any(f in x.name for f in CON_DECIMALES[cual]):
                nuevos += [nodo("DequantizeLinear", [w + "_q", w + "_s"], [w + "_f"], axis=1), nodo("MatMul", [e, w + "_f"], [o], name=x.name)]
            else:
                if e not in visto: nuevos.append(nodo("DynamicQuantizeLinear", [e], [e + "_u", e + "_es", e + "_zp"])); visto.add(e)
                nuevos += [nodo("MatMulInteger", [e + "_u", w + "_q", e + "_zp"], [o + "_i"]), nodo("Cast", [o + "_i"], [o + "_c"], to=onnx.TensorProto.FLOAT),
                           nodo("Mul", [e + "_es", w + "_s"], [o + "_m"]), nodo("Mul", [o + "_c", o + "_m"], [o], name=x.name)]
        elif x.op_type == "Gather" and voz and x.input[0] == voz:
            q, s = cuant(W0[voz], PASO_VOZ, 0); pon(voz + "_q", q); pon(voz + "_s", s); fuera.add(voz); o = x.output[0]
            nuevos += [nodo("Gather", [voz + "_q", w], [o + "_q"], axis=0), nodo("Cast", [o + "_q"], [o + "_c"], to=onnx.TensorProto.FLOAT),
                       nodo("Gather", [voz + "_s", w], [o + "_s"], axis=0), nodo("Mul", [o + "_c", o + "_s"], [o])]
        else: nuevos.append(x)
    for n, W in W0.items():  # lo grande que queda suelto: 8 bits en el archivo, decimales al ejecutar
        if n in fuera or n in add or W.size < 50000 or W.dtype != np.float32 or W.ndim < 2: continue
        q, s = cuant(W.reshape(len(W), -1), PASO_SUELTO, 0); pon(n + "_q", q.reshape(W.shape)); pon(n + "_s", s.reshape(-1)); fuera.add(n)
        nuevos.insert(0, nodo("DequantizeLinear", [n + "_q", n + "_s"], [n], axis=0))
    del g.node[:]; g.node.extend(nuevos)
    quedan = [i for i in g.initializer if i.name not in fuera and i.name not in add] + list(add.values()); del g.initializer[:]; g.initializer.extend(quedan)
    sale = [x for x in g.output if x.name == "pooler_output"]; del g.output[:]; g.output.extend(sale); del g.value_info[:]
    b = m.SerializeToString(); c = zlib.compressobj(9, zlib.DEFLATED, -15, 9, zlib.Z_HUFFMAN_ONLY)
    with open(destino, "wb") as f: f.write(b"LBM1" + struct.pack("<I", len(b)) + c.compress(b) + c.flush())
    print(destino, os.path.getsize(destino))


def main(carpeta):
    baja(carpeta); en = lambda n: os.path.join(carpeta, n)
    voz = Voz(en("partidor.json")); voz.guarda(os.path.join(AQUI, "../motor/src/vocabulario.bin"))
    es = pq.read_table(en("es.parquet")).to_pylist(); por = {r["image_id"]: r for r in pq.read_table(en("en.parquet")).to_pylist()}
    def foto(r):
        b = r["image"]; b = b["bytes"] if isinstance(b, dict) else b
        return ((np.asarray(Image.open(io.BytesIO(b)).convert("RGB").resize((256, 256), 2), np.float32) / 255 - .5) / .5).transpose(2, 0, 1)
    P = [foto(r) for r in es[::8]]
    T = [c for r in es[::8] for c in r["captions"]][:200] + [c for r in es[::8] for c in por[r["image_id"]]["captions"]][:100]
    N = [(lambda i: i + [0] * (64 - len(i)))(voz.ids(c.lower())[:64]) for c in T]
    lotes = lambda n, L: [{n: np.stack(L[k:k + 16])} for k in range(0, len(L), 16)]
    destino = os.path.join(AQUI, "../src/main/assets"); os.makedirs(destino, exist_ok=True)
    reduce(en("vision.onnx"), os.path.join(destino, "foto.modelo"), "foto", medias(en("vision.onnx"), lotes("pixel_values", P), en("tmp.onnx")), voz.usa)
    reduce(en("texto.onnx"), os.path.join(destino, "texto.modelo"), "texto", medias(en("texto.onnx"), lotes("input_ids", [np.array(n) for n in N]), en("tmp.onnx")), voz.usa)
    print("Si es un modelo nuevo: actualiza huellas.sha256 y sube Motor.MODELO.")


if __name__ == "__main__":
    main(sys.argv[1])
