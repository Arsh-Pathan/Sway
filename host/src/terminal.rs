use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::{Arc, Mutex};
use std::time::{Duration, Instant};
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
    use windows::Win32::Foundation::{
        CloseHandle, DuplicateHandle, DUPLICATE_SAME_ACCESS, HANDLE,
    };
    use windows::Win32::Storage::FileSystem::{ReadFile, WriteFile};
    use windows::Win32::System::Console::{
        ClosePseudoConsole, CreatePseudoConsole, ResizePseudoConsole, COORD, HPCON,
    };
    use windows::Win32::System::Pipes::CreatePipe;
    use windows::Win32::System::Threading::{
        CreateProcessW, DeleteProcThreadAttributeList, GetCurrentProcess, GetExitCodeProcess,
        InitializeProcThreadAttributeList, TerminateProcess, UpdateProcThreadAttribute,
        WaitForSingleObject, EXTENDED_STARTUPINFO_PRESENT, INFINITE, LPPROC_THREAD_ATTRIBUTE_LIST,
        PROCESS_INFORMATION, PROC_THREAD_ATTRIBUTE_PSEUDOCONSOLE, STARTF_USESTDHANDLES,
        STARTUPINFOEXW,
    };

    struct ActivePty {
        hpc: isize,
        pty_in_write: isize,
        h_process: isize,
    }

    unsafe impl Send for ActivePty {}

    impl ActivePty {
        fn close(self) {
            unsafe {
                let _ = TerminateProcess(HANDLE(self.h_process as *mut c_void), 0);
                let _ = CloseHandle(HANDLE(self.pty_in_write as *mut c_void));
                ClosePseudoConsole(HPCON(self.hpc));
                let _ = CloseHandle(HANDLE(self.h_process as *mut c_void));
            }
        }
    }

    /// Real-time Windows ConPTY session streaming headless shell I/O without creating any visible
    /// desktop window. Automatically falls back from WSL to PowerShell if WSL exits immediately
    /// (e.g., broken/missing WSL virtual disk).
    pub struct TerminalSession {
        active: Arc<Mutex<Option<ActivePty>>>,
        dims: Arc<Mutex<(u16, u16)>>,
        stop_flag: Arc<AtomicBool>,
    }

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

    fn spawn_raw_conpty(cmd: &str, cols: u16, rows: u16) -> Result<(ActivePty, isize, isize), String> {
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

            // Child-side pipe ends are duplicated into the ConPTY host; close immediately.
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

            let mut wait_proc = HANDLE::default();
            let me = GetCurrentProcess();
            if DuplicateHandle(
                me,
                pi.hProcess,
                me,
                &mut wait_proc,
                0,
                false,
                DUPLICATE_SAME_ACCESS,
            )
            .is_err()
            {
                wait_proc = HANDLE::default();
            }

            info!("Started headless ConPTY session: '{}' ({}x{})", cmd, cols, rows);
            Ok((
                ActivePty {
                    hpc: hpc.0,
                    pty_in_write: pty_in_write.0 as isize,
                    h_process: pi.hProcess.0 as isize,
                },
                pty_out_read.0 as isize,
                wait_proc.0 as isize,
            ))
        }
    }

    fn spawn_reader_thread(
        pty_out_read_raw: isize,
        stop_flag: Arc<AtomicBool>,
        ctrl_tx: mpsc::Sender<Message>,
    ) -> Result<(), String> {
        std::thread::Builder::new()
            .name("sway-conpty-rx".to_string())
            .spawn(move || {
                let h_out = HANDLE(pty_out_read_raw as *mut c_void);
                let mut buf = vec![0u8; 4 + 4096];
                buf[..4].copy_from_slice(TERM_MAGIC);

                loop {
                    let mut n: u32 = 0;
                    let ok = unsafe { ReadFile(h_out, Some(&mut buf[4..]), Some(&mut n), None) };
                    if ok.is_err() || n == 0 {
                        break;
                    }
                    if !stop_flag.load(Ordering::Relaxed) {
                        let packet = Message::Binary(buf[..4 + n as usize].to_vec());
                        if ctrl_tx.blocking_send(packet).is_err() {
                            stop_flag.store(true, Ordering::Relaxed);
                        }
                    }
                }
                unsafe {
                    let _ = CloseHandle(h_out);
                }
            })
            .map(|_| ())
            .map_err(|e| format!("Failed to spawn ConPTY reader thread: {e}"))
    }

    fn spawn_waiter_thread(
        wait_proc_raw: isize,
        active: Arc<Mutex<Option<ActivePty>>>,
        dims: Arc<Mutex<(u16, u16)>>,
        stop_flag: Arc<AtomicBool>,
        ctrl_tx: mpsc::Sender<Message>,
        started_at: Instant,
        allow_ps_fallback: bool,
    ) {
        if wait_proc_raw == 0 {
            return;
        }
        let _ = std::thread::Builder::new()
            .name("sway-conpty-wait".to_string())
            .spawn(move || {
                let h_wait = HANDLE(wait_proc_raw as *mut c_void);
                unsafe {
                    let _ = WaitForSingleObject(h_wait, INFINITE);
                }
                // Give ConPTY a brief moment to flush final output bytes to ReadFile before closing HPCON.
                std::thread::sleep(Duration::from_millis(60));

                let mut exit_code: u32 = 0;
                unsafe {
                    let _ = GetExitCodeProcess(h_wait, &mut exit_code);
                    let _ = CloseHandle(h_wait);
                }

                if stop_flag.load(Ordering::SeqCst) {
                    return;
                }

                if allow_ps_fallback
                    && started_at.elapsed() < Duration::from_secs(4)
                    && exit_code != 0
                {
                    if let Ok(mut guard) = active.lock() {
                        if let Some(dead) = guard.take() {
                            dead.close();
                        }
                    }
                    if stop_flag.load(Ordering::SeqCst) {
                        return;
                    }
                    let _ = ctrl_tx.blocking_send(terminal_frame(
                        b"\r\n\x1b[33m[WSL unavailable - switched to PowerShell]\x1b[0m\r\n",
                    ));
                    let (c, r) = dims.lock().map(|d| *d).unwrap_or((80, 24));
                    match spawn_raw_conpty(shell_command(SHELL_POWERSHELL), c, r) {
                        Ok((ps_pty, ps_out, ps_wait)) => {
                            if let Ok(mut guard) = active.lock() {
                                if stop_flag.load(Ordering::SeqCst) {
                                    ps_pty.close();
                                    if ps_wait != 0 {
                                        unsafe {
                                            let _ = CloseHandle(HANDLE(ps_wait as *mut c_void));
                                        }
                                    }
                                    return;
                                }
                                *guard = Some(ps_pty);
                            }
                            let _ = spawn_reader_thread(ps_out, stop_flag.clone(), ctrl_tx.clone());
                            spawn_waiter_thread(
                                ps_wait,
                                active,
                                dims,
                                stop_flag,
                                ctrl_tx,
                                Instant::now(),
                                false,
                            );
                        }
                        Err(e) => {
                            let msg = format!("\r\n\x1b[31m[PowerShell fallback failed: {e}]\x1b[0m\r\n");
                            let _ = ctrl_tx.blocking_send(terminal_frame(msg.as_bytes()));
                        }
                    }
                    return;
                }

                let _ = ctrl_tx.blocking_send(terminal_frame(
                    b"\r\n\x1b[90m[Shell exited]\x1b[0m\r\n",
                ));
                if let Ok(mut guard) = active.lock() {
                    if let Some(dead) = guard.take() {
                        dead.close();
                    }
                }
            });
    }

    impl TerminalSession {
        pub fn start(
            shell: u8,
            cols: u16,
            rows: u16,
            ctrl_tx: mpsc::Sender<Message>,
        ) -> Result<Self, String> {
            let clamped_cols = cols.clamp(20, 300);
            let clamped_rows = rows.clamp(5, 120);
            let primary = shell_command(shell);
            let want_wsl = shell == SHELL_WSL || shell > SHELL_CMD;

            let (initial_pty, initial_out_read, initial_wait_proc, already_fell_back) =
                match spawn_raw_conpty(primary, clamped_cols, clamped_rows) {
                    Ok(v) => (v.0, v.1, v.2, false),
                    Err(e) if want_wsl => {
                        warn!("Failed to start WSL ({}), falling back to PowerShell", e);
                        let _ = ctrl_tx.try_send(terminal_frame(
                            b"\x1b[33m[WSL unavailable - switched to PowerShell]\x1b[0m\r\n",
                        ));
                        let (ps_pty, ps_out, ps_wait) = spawn_raw_conpty(
                            shell_command(SHELL_POWERSHELL),
                            clamped_cols,
                            clamped_rows,
                        )?;
                        (ps_pty, ps_out, ps_wait, true)
                    }
                    Err(e) => return Err(e),
                };

            let active = Arc::new(Mutex::new(Some(initial_pty)));
            let dims = Arc::new(Mutex::new((clamped_cols, clamped_rows)));
            let stop_flag = Arc::new(AtomicBool::new(false));

            if let Err(e) = spawn_reader_thread(initial_out_read, stop_flag.clone(), ctrl_tx.clone())
            {
                if initial_wait_proc != 0 {
                    unsafe {
                        let _ = CloseHandle(HANDLE(initial_wait_proc as *mut c_void));
                    }
                }
                if let Ok(mut guard) = active.lock() {
                    if let Some(p) = guard.take() {
                        p.close();
                    }
                }
                return Err(e);
            }

            spawn_waiter_thread(
                initial_wait_proc,
                active.clone(),
                dims.clone(),
                stop_flag.clone(),
                ctrl_tx,
                Instant::now(),
                want_wsl && !already_fell_back,
            );

            Ok(Self {
                active,
                dims,
                stop_flag,
            })
        }

        pub fn write(&self, data: &[u8]) {
            if data.is_empty() || self.stop_flag.load(Ordering::Relaxed) {
                return;
            }
            let h_in_raw = match self.active.lock() {
                Ok(guard) => match guard.as_ref() {
                    Some(p) => p.pty_in_write,
                    None => return,
                },
                Err(_) => return,
            };
            let h_in = HANDLE(h_in_raw as *mut c_void);
            let mut offset = 0usize;
            while offset < data.len() {
                let mut written: u32 = 0;
                let res = unsafe { WriteFile(h_in, Some(&data[offset..]), Some(&mut written), None) };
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
            let c = cols.clamp(20, 300);
            let r = rows.clamp(5, 120);
            if let Ok(mut d) = self.dims.lock() {
                *d = (c, r);
            }
            if let Ok(guard) = self.active.lock() {
                if let Some(p) = guard.as_ref() {
                    let size = COORD { X: c as i16, Y: r as i16 };
                    unsafe {
                        let _ = ResizePseudoConsole(HPCON(p.hpc), size);
                    }
                }
            }
        }
    }

    impl Drop for TerminalSession {
        fn drop(&mut self) {
            self.stop_flag.store(true, Ordering::SeqCst);
            if let Ok(mut guard) = self.active.lock() {
                if let Some(pty) = guard.take() {
                    pty.close();
                }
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

    #[test]
    fn test_conpty_wsl_or_powershell_fallback() {
        let (tx, mut rx) = mpsc::channel::<Message>(128);
        let session = TerminalSession::start(SHELL_WSL, 80, 24, tx)
            .expect("failed to start WSL/fallback ConPTY session");

        let deadline = Instant::now() + Duration::from_secs(9);
        let start_time = Instant::now();
        let mut sent_cmd = false;
        let mut collected = Vec::new();
        while Instant::now() < deadline {
            match rx.try_recv() {
                Ok(Message::Binary(bin)) => {
                    assert!(bin.starts_with(TERM_MAGIC));
                    collected.extend_from_slice(&bin[4..]);
                    let s = String::from_utf8_lossy(&collected);
                    if !sent_cmd && (s.contains("PS ") || start_time.elapsed() > Duration::from_secs(2)) {
                        sent_cmd = true;
                        session.write(b"echo SWAY_AUTO_OK\r\n");
                    }
                    if s.contains("SWAY_AUTO_OK") {
                        break;
                    }
                }
                Ok(_) => {}
                Err(mpsc::error::TryRecvError::Empty) => {
                    if !sent_cmd && start_time.elapsed() > Duration::from_secs(2) {
                        sent_cmd = true;
                        session.write(b"echo SWAY_AUTO_OK\r\n");
                    }
                    std::thread::sleep(Duration::from_millis(25));
                }
                Err(mpsc::error::TryRecvError::Disconnected) => break,
            }
        }

        let text = String::from_utf8_lossy(&collected);
        assert!(
            text.contains("SWAY_AUTO_OK"),
            "WSL or PowerShell auto-fallback did not echo marker; got: {:?}",
            text
        );
        drop(session);
    }
}
