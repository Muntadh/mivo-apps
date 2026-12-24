"""A receipt printer that keeps the paper: listens on 9100, writes each receipt it gets as a picture. printer.py OUT_DIR"""
import socket, sys, os
def paper(b):
    rows, w, i, cut = [], 0, 0, False
    while i < len(b):
        if b[i:i+4] == b'\x1dv0\x00':
            rb, n = b[i+4] | b[i+5] << 8, b[i+6] | b[i+7] << 8
            i += 8; w = rb * 8
            rows += [b[i+k*rb:i+k*rb+rb] for k in range(n)]; i += rb * n
        elif b[i:i+2] == b'\x1b@': i += 2
        elif b[i:i+2] == b'\x1bd': i += 3
        elif b[i:i+3] == b'\x1dVB': i += 4; cut = True
        else: raise SystemExit('unknown byte %d at %d of %d' % (b[i], i, len(b)))
    return w, rows, cut
if __name__ == '__main__':
    out = sys.argv[1]; os.makedirs(out, exist_ok=True)
    s = socket.create_server(('0.0.0.0', 9100)); n = 0
    print('printer ready', flush=True)
    while True:
        c, _ = s.accept(); b = b''
        while True:
            d = c.recv(65536)
            if not d: break
            b += d
        c.close()
        if not b: continue # someone looking for printers
        n += 1
        try:
            w, rows, cut = paper(b)
            open(f'{out}/receipt-{n}.pbm', 'wb').write(b'P4\n%d %d\n' % (w, len(rows)) + b''.join(rows))
            print('receipt', n, w, 'dots wide', len(rows), 'rows', len(b), 'bytes', 'cut' if cut else 'NOT CUT', flush=True)
        except BaseException as e: print('BAD', e, flush=True)
