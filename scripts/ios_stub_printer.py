import os
import socket
import threading

HOST = "127.0.0.1"
PORT = 9100
OUTPUT = os.environ.get("IOS_STUB_OUTPUT", "build/ios/received_print_job.bin")

os.makedirs(os.path.dirname(OUTPUT), exist_ok=True)
try:
    os.remove(OUTPUT)
except FileNotFoundError:
    pass


def handle(connection):
    with connection:
        connection.settimeout(0.5)
        while True:
            try:
                chunk = connection.recv(4096)
            except socket.timeout:
                continue
            except OSError:
                break
            if not chunk:
                break

            with open(OUTPUT, "ab", buffering=0) as output:
                output.write(chunk)

            index = 0
            while index + 2 < len(chunk):
                if chunk[index:index + 2] == b"\x10\x04":
                    connection.sendall(b"\x12")
                    index += 3
                else:
                    index += 1


with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as server:
    server.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    server.bind((HOST, PORT))
    server.listen()
    print(f"Stub printer listening on {HOST}:{PORT}", flush=True)
    while True:
        connection, _ = server.accept()
        threading.Thread(target=handle, args=(connection,), daemon=True).start()
