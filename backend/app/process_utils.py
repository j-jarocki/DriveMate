"""Small subprocess helper used to enforce hard tool execution deadlines."""
from dataclasses import dataclass
import subprocess
from typing import Mapping, Optional, Sequence


@dataclass(frozen=True)
class ProcessResult:
    returncode: int
    stdout: str
    stderr: str
    timed_out: bool
    pid: int


def run_process_with_timeout(command: Sequence[str], input_text: str, timeout_s: float,
                             cwd: Optional[str] = None,
                             env: Optional[Mapping[str, str]] = None) -> ProcessResult:
    """Run one child process and forcibly terminate it when its deadline expires."""
    if timeout_s <= 0:
        raise ValueError("timeout_s must be positive")
    proc = subprocess.Popen(list(command), stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                            stderr=subprocess.PIPE, text=True, encoding="utf-8", errors="replace",
                            cwd=cwd, env=dict(env) if env is not None else None)
    try:
        stdout, stderr = proc.communicate(input=input_text, timeout=timeout_s)
        return ProcessResult(proc.returncode or 0, stdout, stderr, False, proc.pid)
    except subprocess.TimeoutExpired:
        proc.kill()
        stdout, stderr = proc.communicate()
        return ProcessResult(proc.returncode if proc.returncode is not None else -1,
                             stdout, stderr, True, proc.pid)
