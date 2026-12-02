use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Arc;
use tokio::sync::mpsc;
use tokio_tungstenite::tungstenite::protocol::Message;
use tracing::{info, warn};

pub const SHELL_WSL: u8 = 0;
pub const SHELL_POWERSHELL: u8 = 1;
pub const SHELL_CMD: u8 = 2;
pub const TERM_MAGIC: &[u8; 4] = b"SWTR";

/// Formats a `SWTR`-prefixed binary WebSocket frame carrying raw ANSI/UTF-8 terminal bytes.
pub fn terminal_frame(payload: &[u8]) -> Message {
    let mut out = Vec::with_capacity(4 + payload.len());
    out.extend_from_slice(TERM_MAGIC);
    out.extend_from_slice(payload);
    Message::Binary(out)
}

#[cfg(windows)]
mod platform {
    use super::*;
    use std::ffi::c_void;
    use windows::core::{PCWSTR, PWSTR};
    use windows::Win32::Foundation::{CloseHandle, HANDLE};
    use windows::Win32::Storage::FileSystem::{ReadFile, WriteFile};
    use windows::Win32::System::Console::{
        ClosePseudoConsole, CreatePseudoConsole, ResizePseudoConsole, COORD, HPCON,
    };
    use windows::Win32::System::Pipes::CreatePipe;
    use windows::Win32::System::Threading::{
        CreateProcessW, DeleteProcThreadAttributeList, InitializeProcThreadAttributeList,
        TerminateProcess, UpdateProcThreadAttribute, EXTENDED_STARTUPINFO_PRESENT,
        LPPROC_THREAD_ATTRIBUTE_LIST, PROCESS_INFORMATION, PROC_THREAD_ATTRIBUTE_PSEUDOCONSOLE,
        STARTF_USESTDHANDLES, STARTUPINFOEXW,
    };

    /// Real-time Windows ConPTY session streaming headless shell I/O without creating any visible
    /// desktop window.
    pub struct TerminalSession {
        hpc: isize,
        pty_in_write: isize,
        h_process: isize,
        stop_flag: Arc<AtomicBool>,
    }

    // All Win32 handles are owned exclusively by this struct and mutated only via `&mut self` in
    // SessionCtx (the reader thread holds sole ownership of `pty_out_read`).
    unsafe impl Send for TerminalSession {}

    fn encode_wide_z(s: &str) -> Vec<u16> {
        s.encode_utf16().chain(std::iter::once(0)).collect()
    }

    fn shell_command(shell: u8) -> &'static str {
        match shell {
            SHELL_POWERSHELL => "powershell.exe -NoLogo",
            SHELL_CMD => "cmd.exe",
            _ => "wsl.exe",
        }
    }

    fn spawn_conpty(
        cmd: &str,
        cols: u16,
        rows: u16,
        ctrl_tx: mpsc::Sender<Message>,
    ) -> Result<TerminalSession, String> {
        let cols = cols.clamp(20, 300) as i16;
        let rows = rows.clamp(5, 120) as i16;

        unsafe {
            let mut pty_in_read = HANDLE::default();
            let mut pty_in_write = HANDLE::default();
            CreatePipe(&mut pty_in_read, &mut pty_in_write, None, 0)
                .map_err(|e| format!("CreatePipe(in) failed: {e}"))?;

            let mut pty_out_read = HANDLE::default();
            let mut pty_out_write = HANDLE::default();
            if let Err(e) = CreatePipe(&mut pty_out_read, &mut pty_out_write, None, 0) {
                let _ = CloseHandle(pty_in_read);
                let _ = CloseHandle(pty_in_write);
                return Err(format!("CreatePipe(out) failed: {e}"));
            }

            let size = COORD { X: cols, Y: rows };
            let hpc = match CreatePseudoConsole(size, pty_in_read, pty_out_write, 0) {
                Ok(h) => h,
                Err(e) => {
                    let _ = CloseHandle(pty_in_read);
                    let _ = CloseHandle(pty_in_write);
                    let _ = CloseHandle(pty_out_read);
                    let _ = CloseHandle(pty_out_write);
                    return Err(format!("CreatePseudoConsole failed: {e}"));
                }
            };

            // Child-side pipe ends are duplicated into the ConPTY host; close them immediately
            // so EOF propagates cleanly when the pseudo console closes.
            let _ = CloseHandle(pty_in_read);
            let _ = CloseHandle(pty_out_write);

            let mut attr_size: usize = 0;
            let _ = InitializeProcThreadAttributeList(
                LPPROC_THREAD_ATTRIBUTE_LIST::default(),
                1,
                0,
                &mut attr_size,
            );
            if attr_size == 0 {
                let _ = CloseHandle(pty_in_write);
                let _ = CloseHandle(pty_out_read);
                ClosePseudoConsole(hpc);
                return Err("InitializeProcThreadAttributeList returned zero size".to_string());
            }

            let mut attr_buf = vec![0u8; attr_size];
            let attr_list = LPPROC_THREAD_ATTRIBUTE_LIST(attr_buf.as_mut_ptr() as *mut c_void);
            if let Err(e) = InitializeProcThreadAttributeList(attr_list, 1, 0, &mut attr_size) {
                let _ = CloseHandle(pty_in_write);
                let _ = CloseHandle(pty_out_read);
                ClosePseudoConsole(hpc);
                return Err(format!("InitializeProcThreadAttributeList failed: {e}"));
            }

            if let Err(e) = UpdateProcThreadAttribute(
                attr_list,
                0,
                PROC_THREAD_ATTRIBUTE_PSEUDOCONSOLE as usize,
                Some(hpc.0 as *const c_void),
                std::mem::size_of::<HPCON>(),
                None,
                None,
            ) {
                DeleteProcThreadAttributeList(attr_list);
                let _ = CloseHandle(pty_in_write);
                let _ = CloseHandle(pty_out_read);
                ClosePseudoConsole(hpc);
                return Err(format!("UpdateProcThreadAttribute failed: {e}"));
            }

            let mut si: STARTUPINFOEXW = std::mem::zeroed();
            si.StartupInfo.cb = std::mem::size_of::<STARTUPINFOEXW>() as u32;
            si.StartupInfo.dwFlags = STARTF_USESTDHANDLES;
            si.lpAttributeList = attr_list;

            let mut cmd_wide = encode_wide_z(cmd);
            let cwd_wide = std::env::var("USERPROFILE")
                .ok()
                .filter(|s| !s.is_empty())
                .map(|s| encode_wide_z(&s));
            let cwd_ptr = match &cwd_wide {
                Some(w) => PCWSTR(w.as_ptr()),
                None => PCWSTR::null(),
            };

            let mut pi: PROCESS_INFORMATION = std::mem::zeroed();
            let create_res = CreateProcessW(
                PCWSTR::null(),
                PWSTR(cmd_wide.as_mut_ptr()),
                None,
                None,
                false,
                EXTENDED_STARTUPINFO_PRESENT,
                None,
                cwd_ptr,
                &si.StartupInfo,
                &mut pi,
            );
            DeleteProcThreadAttributeList(attr_list);

            if let Err(e) = create_res {
                let _ = CloseHandle(pty_in_write);
                let _ = CloseHandle(pty_out_read);
                ClosePseudoConsole(hpc);
                return Err(format!("CreateProcessW('{cmd}') failed: {e}"));
            }

            if !pi.hThread.is_invalid() {
                let _ = CloseHandle(pi.hThread);
            }

            let stop_flag = Arc::new(AtomicBool::new(false));
            let stop_reader = stop_flag.clone();
            let pty_out_read_raw = pty_out_read.0 as isize;

            std::thread::Builder::new()
                .name("sway-conpty-rx".to_string())
                .spawn(move || {
                    let h_out = HANDLE(pty_out_read_raw as *mut c_void);
                    let mut buf = vec![0u8; 4 + 4096];
                    buf[..4].copy_from_slice(TERM_MAGIC);

                    loop {
                        let mut n: u32 = 0;
                        let ok = ReadFile(h_out, Some(&mut buf[4..]), Some(&mut n), None);
                        if ok.is_err() || n == 0 {
                            break;
                        }
                        if !stop_reader.load(Ordering::Relaxed) {
                            let packet = Message::Binary(buf[..4 + n as usize].to_vec());
                            if ctrl_tx.blocking_send(packet).is_err() {
                                // Channel closed; keep draining until Drop finishes ClosePseudoConsole.
                                stop_reader.store(true, Ordering::Relaxed);
                            }
                        }
                    }

                    if !stop_reader.load(Ordering::Relaxed) {
                        let _ = ctrl_tx.blocking_send(terminal_frame(
                            b"\r\n\x1b[90m[Shell exited]\x1b[0m\r\n",
                        ));
                    }
                    let _ = CloseHandle(h_out);
                })
                .map_err(|e| format!("Failed to spawn ConPTY reader thread: {e}"))?;

            info!("Started headless ConPTY session: '{}' ({}x{})", cmd, cols, rows);
            Ok(TerminalSession {
                hpc: hpc.0,
                pty_in_write: pty_in_write.0 as isize,
                h_process: pi.hProcess.0 as isize,
                stop_flag,
            })
        }
    }

    impl TerminalSession {
        pub fn start(
            shell: u8,
            cols: u16,
            rows: u16,
            ctrl_tx: mpsc::Sender<Message>,
        ) -> Result<Self, String> {
            let primary = shell_command(shell);
            match spawn_conpty(primary, cols, rows, ctrl_tx.clone()) {
                Ok(s) => Ok(s),
                Err(e) if shell == SHELL_WSL || shell > SHELL_CMD => {
                    warn!("Failed to start WSL ({}), falling back to PowerShell", e);
                    let _ = ctrl_tx.try_send(terminal_frame(
                        b"\x1b[33m[WSL unavailable, falling back to PowerShell]\x1b[0m\r\n",
                    ));
                    spawn_conpty(shell_command(SHELL_POWERSHELL), cols, rows, ctrl_tx)
                }
                Err(e) => Err(e),
            }
        }

        pub fn write(&self, data: &[u8]) {
            if data.is_empty() || self.stop_flag.load(Ordering::Relaxed) {
                return;
            }
            let h_in = HANDLE(self.pty_in_write as *mut c_void);
            let mut offset = 0usize;
            while offset < data.len() {
                let mut written: u32 = 0;
                let res = unsafe {
                    WriteFile(h_in, Some(&data[offset..]), Some(&mut written), None)
                };
                if res.is_err() || written == 0 {
                    break;
                }
                offset += written as usize;
            }
        }

        pub fn resize(&self, cols: u16, rows: u16) {
            if self.stop_flag.load(Ordering::Relaxed) {
                return;
            }
            let size = COORD {
                X: cols.clamp(20, 300) as i16,
                Y: rows.clamp(5, 120) as i16,
            };
            unsafe {
                let _ = ResizePseudoConsole(HPCON(self.hpc), size);
            }
        }
    }

    impl Drop for TerminalSession {
        fn drop(&mut self) {
            self.stop_flag.store(true, Ordering::SeqCst);
            unsafe {
                let _ = TerminateProcess(HANDLE(self.h_process as *mut c_void), 0);
                let _ = CloseHandle(HANDLE(self.pty_in_write as *mut c_void));
                ClosePseudoConsole(HPCON(self.hpc));
                let _ = CloseHandle(HANDLE(self.h_process as *mut c_void));
            }
            info!("Closed headless ConPTY session");
        }
    }
}

#[cfg(not(windows))]
mod platform {
    use super::*;

    pub struct TerminalSession;

    impl TerminalSession {
        pub fn start(
            _shell: u8,
            _cols: u16,
            _rows: u16,
            _ctrl_tx: mpsc::Sender<Message>,
        ) -> Result<Self, String> {
            Err("ConPTY terminal mode is only supported on Windows".to_string())
        }

        pub fn write(&self, _data: &[u8]) {}

        pub fn resize(&self, _cols: u16, _rows: u16) {}
    }
}

pub use platform::TerminalSession;

#[cfg(all(test, windows))]
mod tests {
    use super::*;
    use std::time::{Duration, Instant};

    #[test]
    fn test_conpty_cmd_echo_and_shutdown() {
        let (tx, mut rx) = mpsc::channel::<Message>(128);
        let session = TerminalSession::start(SHELL_CMD, 80, 24, tx)
            .expect("failed to start cmd.exe ConPTY session");

        session.write(b"echo SWAY_PTY_OK\r\n");

        let deadline = Instant::now() + Duration::from_secs(5);
        let mut collected = Vec::new();
        while Instant::now() < deadline {
            match rx.try_recv() {
                Ok(Message::Binary(bin)) => {
                    assert!(
                        bin.starts_with(TERM_MAGIC),
                        "expected SWTR prefix on terminal frame"
                    );
                    collected.extend_from_slice(&bin[4..]);
                    if String::from_utf8_lossy(&collected).contains("SWAY_PTY_OK") {
                        break;
                    }
                }
                Ok(_) => {}
                Err(mpsc::error::TryRecvError::Empty) => {
                    std::thread::sleep(Duration::from_millis(25));
                }
                Err(mpsc::error::TryRecvError::Disconnected) => break,
            }
        }

        let text = String::from_utf8_lossy(&collected);
        assert!(
            text.contains("SWAY_PTY_OK"),
            "ConPTY output did not contain echo marker; got: {:?}",
            text
        );

        session.resize(100, 30);
        drop(session);
    }

    #[test]
    fn test_conpty_powershell_smoke() {
        let (tx, mut rx) = mpsc::channel::<Message>(128);
        let session = TerminalSession::start(SHELL_POWERSHELL, 80, 24, tx)
            .expect("failed to start PowerShell ConPTY session");

        session.write(b"Write-Output SWAY_PS_OK\r\n");

        let deadline = Instant::now() + Duration::from_secs(6);
        let mut collected = Vec::new();
        while Instant::now() < deadline {
            match rx.try_recv() {
                Ok(Message::Binary(bin)) => {
                    assert!(bin.starts_with(TERM_MAGIC));
                    collected.extend_from_slice(&bin[4..]);
                    if String::from_utf8_lossy(&collected).contains("SWAY_PS_OK") {
                        break;
                    }
                }
                Ok(_) => {}
                Err(mpsc::error::TryRecvError::Empty) => {
                    std::thread::sleep(Duration::from_millis(25));
                }
                Err(mpsc::error::TryRecvError::Disconnected) => break,
            }
        }

        let text = String::from_utf8_lossy(&collected);
        assert!(
            text.contains("SWAY_PS_OK"),
            "PowerShell ConPTY did not echo marker; got: {:?}",
            text
        );
        drop(session);
    }
}
