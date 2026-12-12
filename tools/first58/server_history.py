"""Bounded, signed summary of owner and publication transitions."""
import re
import time
import uuid

from .bridge67 import read, write

NAME = 'events104'
LIMIT = 24
CODE = re.compile(r'[A-Z][A-Z0-9_]{0,100}')
LABEL = re.compile(r'[A-Za-z0-9_-]{1,40}')


def validate(rows):
    lines = rows.split('\n') if rows else []
    if len(lines) > LIMIT:
        raise ValueError('SERVER104_HISTORY')
    previous = 0
    for line in lines:
        fields = line.split('|')
        if len(fields) != 8:
            raise ValueError('SERVER104_HISTORY')
        tick, serial, kind, phase, generation, label, release, reason = fields
        if (not tick.isascii() or not tick.isdigit() or not 0 < int(tick) < 10**16
                or not serial.isascii() or not serial.isdigit() or not previous < int(serial) < 10**12
                or kind not in {'SERVER', 'RELEASE'} or not CODE.fullmatch(phase)
                or not generation.isascii() or not generation.isdigit() or not 0 <= int(generation) < 10**9
                or not LABEL.fullmatch(label) or (reason and not CODE.fullmatch(reason))
                or (release != 'none' and (str(uuid.UUID(release)) != release or not uuid.UUID(release).int))):
            raise ValueError('SERVER104_HISTORY')
        previous = int(serial)
    return lines, previous


class ServerHistory:
    def __init__(self, server, root, key):
        self.path = root / NAME
        self.profile = str(server)
        self.key = key
        self.rows = []
        self.serial = 0
        self.damaged = False
        if self.path.exists():
            try:
                saved = read(self.path, key)
                if saved.keys() != {'schema', 'profile', 'rows'} or saved['schema'] != '104' or saved['profile'] != self.profile:
                    raise ValueError('SERVER104_HISTORY')
                self.rows, self.serial = validate(saved['rows'])
            except (OSError, ValueError):
                self.damaged = True

    def append(self, kind, phase, generation, *, label='none', release='none', reason=''):
        if self.damaged:
            return
        reason = reason if CODE.fullmatch(reason) else ''
        row = (str(int(time.time() * 1000)), str(self.serial + 1), kind, phase, str(generation), label, release, reason)
        rows = [*self.rows[-(LIMIT-1):], '|'.join(row)]
        payload = '\n'.join(rows)
        try:
            validate(payload)
            write(self.path, self.key, dict(schema='104', profile=self.profile, rows=payload))
        except (OSError, ValueError):
            return
        self.serial += 1
        self.rows = rows
