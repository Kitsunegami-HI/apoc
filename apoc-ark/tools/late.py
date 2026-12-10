"""Passes a connection on, late, as if its two ends were far apart.

    python apoc-ark/tools/late.py <port to listen at> <port to pass on to> <milliseconds each way>

On this machine only. For looking at how the mod behaves on somebody else's server (TripScenes).
"""
import asyncio
import sys


async def pass_on(reader: asyncio.StreamReader, writer: asyncio.StreamWriter, late: float) -> None:
    """Writes what comes in {@code late} seconds later, in order."""
    waiting: asyncio.Queue = asyncio.Queue()
    clock = asyncio.get_running_loop().time

    async def send() -> None:
        while True:
            when, data = await waiting.get()
            await asyncio.sleep(max(0.0, when - clock()))
            if not data:
                writer.close()
                return
            writer.write(data)
            await writer.drain()

    sending = asyncio.create_task(send())
    try:
        while data := await reader.read(65536):
            waiting.put_nowait((clock() + late, data))
    except ConnectionError:
        pass
    waiting.put_nowait((clock() + late, b''))
    await asyncio.wait([sending])


async def main(listen: int, to: int, late: float) -> None:
    async def joined(reader: asyncio.StreamReader, writer: asyncio.StreamWriter) -> None:
        there_reader, there_writer = await asyncio.open_connection('127.0.0.1', to)
        await asyncio.gather(pass_on(reader, there_writer, late), pass_on(there_reader, writer, late))

    async with await asyncio.start_server(joined, '127.0.0.1', listen) as server:
        print(f'{listen} -> {to}, {late * 1000:.0f} ms late each way', flush=True)
        await server.serve_forever()


if __name__ == '__main__':
    asyncio.run(main(int(sys.argv[1]), int(sys.argv[2]), int(sys.argv[3]) / 1000))
