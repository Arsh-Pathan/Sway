use std::io::Cursor;
use byteorder::{LittleEndian, ReadBytesExt};
use thiserror::Error;

#[derive(Debug, PartialEq, Clone)]
pub enum InputPacket {
    MouseMove { dx: i16, dy: i16 },
    MouseDown { button: u8 },
    MouseUp { button: u8 },
    MouseScroll { delta_y: i16, delta_x: i16 },
    KeyDown { vkey: u16, modifiers: u8 },
    KeyUp { vkey: u16 },
    TextInput { text: String },
    SwitchMonitor { monitor_index: u8 },
    SetQuality { mode: u8 },
    TouchDirect { norm_x: u16, norm_y: u16, action: u8 },
    SetPrivacyCurtain { enabled: bool },
    ChangeResolution { mode: u8 },
    ChangeOrientation { vertical: bool },
    ClipboardSync { text: String },
    SystemCommand { action: u8 },
    SetStreaming { enabled: bool },
    SetAudioConfig { speaker_enabled: bool, mic_enabled: bool },
    SetViewport { max_dim: u16 },
    TerminalStart { shell: u8, cols: u16, rows: u16 },
    TerminalInput { data: Vec<u8> },
    TerminalResize { cols: u16, rows: u16 },
    TerminalStop,
}

#[derive(Debug, Error)]
pub enum ProtocolError {
    #[error("packet too short")]
    TooShort,
    #[error("unrecognized opcode: {0:#04x}")]
    UnknownOpCode(u8),
    #[error("payload exceeds maximum allowed length: {0} bytes")]
    PayloadTooLarge(usize),
    #[error("invalid parameter range: {0}")]
    InvalidParameter(&'static str),
    #[error("invalid utf-8 text payload")]
    InvalidUtf8,
    #[error("io error: {0}")]
    Io(#[from] std::io::Error),
}

const MAX_TEXT_PAYLOAD_LEN: usize = 32 * 1024; // 32KB max safe text payload
const MAX_TERMINAL_INPUT_LEN: usize = 16 * 1024; // 16KB max raw terminal input chunk

impl InputPacket {
    pub fn parse(buf: &[u8]) -> Result<Self, ProtocolError> {
        if buf.is_empty() {
            return Err(ProtocolError::TooShort);
        }

        let mut rdr = Cursor::new(&buf[1..]);
        let opcode = buf[0];

        match opcode {
            0x01 => {
                let dx = rdr.read_i16::<LittleEndian>()?;
                let dy = rdr.read_i16::<LittleEndian>()?;
                Ok(InputPacket::MouseMove { dx, dy })
            }
            0x02 => {
                let button = rdr.read_u8()?;
                if !(1..=3).contains(&button) {
                    return Err(ProtocolError::InvalidParameter("invalid mouse button"));
                }
                Ok(InputPacket::MouseDown { button })
            }
            0x03 => {
                let button = rdr.read_u8()?;
                if !(1..=3).contains(&button) {
                    return Err(ProtocolError::InvalidParameter("invalid mouse button"));
                }
                Ok(InputPacket::MouseUp { button })
            }
            0x04 => {
                let delta_y = rdr.read_i16::<LittleEndian>()?;
                let delta_x = rdr.read_i16::<LittleEndian>().unwrap_or(0);
                Ok(InputPacket::MouseScroll { delta_y, delta_x })
            }
            0x05 => {
                let vkey = rdr.read_u16::<LittleEndian>()?;
                let modifiers = rdr.read_u8().unwrap_or(0);
                Ok(InputPacket::KeyDown { vkey, modifiers })
            }
            0x06 => {
                let vkey = rdr.read_u16::<LittleEndian>()?;
                Ok(InputPacket::KeyUp { vkey })
            }
            0x07 => {
                let len = rdr.read_u16::<LittleEndian>()? as usize;
                if len > MAX_TEXT_PAYLOAD_LEN {
                    return Err(ProtocolError::PayloadTooLarge(len));
                }
                if buf.len() < 3 + len {
                    return Err(ProtocolError::TooShort);
                }
                let text = std::str::from_utf8(&buf[3..3 + len])
                    .map_err(|_| ProtocolError::InvalidUtf8)?
                    .to_owned();
                Ok(InputPacket::TextInput { text })
            }
            0x08 => {
                let monitor_index = rdr.read_u8()?;
                Ok(InputPacket::SwitchMonitor { monitor_index })
            }
            0x09 => {
                let mode = rdr.read_u8()?;
                Ok(InputPacket::SetQuality { mode })
            }
            0x0A => {
                let norm_x = rdr.read_u16::<LittleEndian>()?;
                let norm_y = rdr.read_u16::<LittleEndian>()?;
                let action = rdr.read_u8()?;
                if action > 2 {
                    return Err(ProtocolError::InvalidParameter("invalid touch action"));
                }
                Ok(InputPacket::TouchDirect { norm_x, norm_y, action })
            }
            0x0B => {
                let enabled = rdr.read_u8()? != 0;
                Ok(InputPacket::SetPrivacyCurtain { enabled })
            }
            0x0C => {
                let mode = rdr.read_u8()?;
                Ok(InputPacket::ChangeResolution { mode })
            }
            0x0D => {
                let vertical = rdr.read_u8()? != 0;
                Ok(InputPacket::ChangeOrientation { vertical })
            }
            0x0E => {
                let len = rdr.read_u16::<LittleEndian>()? as usize;
                if len > MAX_TEXT_PAYLOAD_LEN {
                    return Err(ProtocolError::PayloadTooLarge(len));
                }
                if buf.len() < 3 + len {
                    return Err(ProtocolError::TooShort);
                }
                let text = std::str::from_utf8(&buf[3..3 + len])
                    .map_err(|_| ProtocolError::InvalidUtf8)?
                    .to_owned();
                Ok(InputPacket::ClipboardSync { text })
            }
            0x0F => {
                let action = rdr.read_u8()?;
                if !(1..=100).contains(&action) {
                    return Err(ProtocolError::InvalidParameter("invalid system command action"));
                }
                Ok(InputPacket::SystemCommand { action })
            }
            0x10 => {
                let enabled = rdr.read_u8()? != 0;
                Ok(InputPacket::SetStreaming { enabled })
            }
            0x11 => {
                let speaker_enabled = rdr.read_u8()? != 0;
                let mic_enabled = rdr.read_u8()? != 0;
                Ok(InputPacket::SetAudioConfig { speaker_enabled, mic_enabled })
            }
            0x12 => {
                let max_dim = rdr.read_u16::<LittleEndian>()?.clamp(480, 3840);
                Ok(InputPacket::SetViewport { max_dim })
            }
            0x13 => {
                let shell = rdr.read_u8()?;
                if shell > 2 {
                    return Err(ProtocolError::InvalidParameter("invalid terminal shell"));
                }
                let cols = rdr.read_u16::<LittleEndian>()?.clamp(20, 300);
                let rows = rdr.read_u16::<LittleEndian>()?.clamp(5, 120);
                Ok(InputPacket::TerminalStart { shell, cols, rows })
            }
            0x14 => {
                let len = rdr.read_u16::<LittleEndian>()? as usize;
                if len > MAX_TERMINAL_INPUT_LEN {
                    return Err(ProtocolError::PayloadTooLarge(len));
                }
                if buf.len() < 3 + len {
                    return Err(ProtocolError::TooShort);
                }
                Ok(InputPacket::TerminalInput {
                    data: buf[3..3 + len].to_vec(),
                })
            }
            0x15 => {
                let cols = rdr.read_u16::<LittleEndian>()?.clamp(20, 300);
                let rows = rdr.read_u16::<LittleEndian>()?.clamp(5, 120);
                Ok(InputPacket::TerminalResize { cols, rows })
            }
            0x16 => Ok(InputPacket::TerminalStop),
            _ => Err(ProtocolError::UnknownOpCode(opcode)),
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn test_parse_mouse_move() {
        let bytes = vec![0x01, 0x0C, 0x00, 0xFB, 0xFF];
        let packet = InputPacket::parse(&bytes).expect("parse failed");
        assert_eq!(packet, InputPacket::MouseMove { dx: 12, dy: -5 });
    }

    #[test]
    fn test_parse_mouse_down_and_up() {
        let down_bytes = vec![0x02, 0x01];
        assert_eq!(
            InputPacket::parse(&down_bytes).unwrap(),
            InputPacket::MouseDown { button: 1 }
        );

        let up_bytes = vec![0x03, 0x02];
        assert_eq!(
            InputPacket::parse(&up_bytes).unwrap(),
            InputPacket::MouseUp { button: 2 }
        );
    }

    #[test]
    fn test_parse_scroll() {
        let bytes = vec![0x04, 0x78, 0x00, 0x00, 0x00];
        assert_eq!(
            InputPacket::parse(&bytes).unwrap(),
            InputPacket::MouseScroll { delta_y: 120, delta_x: 0 }
        );
    }

    #[test]
    fn test_parse_text_input() {
        let mut bytes = vec![0x07, 0x05, 0x00];
        bytes.extend_from_slice(b"Hello");
        assert_eq!(
            InputPacket::parse(&bytes).unwrap(),
            InputPacket::TextInput { text: "Hello".to_string() }
        );
    }

    #[test]
    fn test_parse_monitor_and_quality() {
        let mon = vec![0x08, 0x01];
        assert_eq!(
            InputPacket::parse(&mon).unwrap(),
            InputPacket::SwitchMonitor { monitor_index: 1 }
        );

        let qual = vec![0x09, 0x02];
        assert_eq!(
            InputPacket::parse(&qual).unwrap(),
            InputPacket::SetQuality { mode: 2 }
        );
    }

    #[test]
    fn test_parse_clipboard_and_system() {
        let mut clip = vec![0x0E, 0x04, 0x00];
        clip.extend_from_slice(b"Sway");
        assert_eq!(
            InputPacket::parse(&clip).unwrap(),
            InputPacket::ClipboardSync { text: "Sway".to_string() }
        );

        let sys = vec![0x0F, 0x02];
        assert_eq!(
            InputPacket::parse(&sys).unwrap(),
            InputPacket::SystemCommand { action: 2 }
        );

        let vp = vec![0x12, 0x00, 0x05]; // 1280 = 0x0500 little-endian
        assert_eq!(
            InputPacket::parse(&vp).unwrap(),
            InputPacket::SetViewport { max_dim: 1280 }
        );

        let vp_clamped = vec![0x12, 0x64, 0x00]; // 100 clamps up to 480
        assert_eq!(
            InputPacket::parse(&vp_clamped).unwrap(),
            InputPacket::SetViewport { max_dim: 480 }
        );
    }

    #[test]
    fn test_protocol_security_bounds() {
        // Invalid mouse button (0 or >3)
        assert!(InputPacket::parse(&[0x02, 0x00]).is_err());
        assert!(InputPacket::parse(&[0x02, 0x04]).is_err());
        assert!(InputPacket::parse(&[0x03, 0x00]).is_err());
        assert!(InputPacket::parse(&[0x03, 0x04]).is_err());

        // Middle button (3) is valid!
        assert!(InputPacket::parse(&[0x02, 0x03]).is_ok());
        assert!(InputPacket::parse(&[0x03, 0x03]).is_ok());

        // Invalid touch action (>2)
        assert!(InputPacket::parse(&[0x0A, 0x00, 0x00, 0x00, 0x00, 0x09]).is_err());

        // Invalid system command (<1 or >100)
        assert!(InputPacket::parse(&[0x0F, 0x00]).is_err());
        assert!(InputPacket::parse(&[0x0F, 101]).is_err());
        assert!(InputPacket::parse(&[0x0F, 51]).is_ok());
        assert!(InputPacket::parse(&[0x0F, 39]).is_ok());
    }

    #[test]
    fn test_parse_terminal_packets() {
        // TerminalStart: shell=0 (WSL), cols=80, rows=24
        let start = vec![0x13, 0x00, 0x50, 0x00, 0x18, 0x00];
        assert_eq!(
            InputPacket::parse(&start).unwrap(),
            InputPacket::TerminalStart { shell: 0, cols: 80, rows: 24 }
        );

        // TerminalStart clamping + invalid shell rejection
        let clamped = vec![0x13, 0x02, 0x05, 0x00, 0x00, 0x02]; // cols=5->20, rows=512->120
        assert_eq!(
            InputPacket::parse(&clamped).unwrap(),
            InputPacket::TerminalStart { shell: 2, cols: 20, rows: 120 }
        );
        assert!(InputPacket::parse(&[0x13, 0x03, 0x50, 0x00, 0x18, 0x00]).is_err());

        // TerminalInput: raw control bytes + UTF-8
        let mut inp = vec![0x14, 0x04, 0x00];
        inp.extend_from_slice(b"ls\x03\r");
        assert_eq!(
            InputPacket::parse(&inp).unwrap(),
            InputPacket::TerminalInput { data: b"ls\x03\r".to_vec() }
        );

        // Oversized TerminalInput (> 16KB) rejected
        let oversized = vec![0x14, 0x01, 0x40]; // 16385 bytes
        assert!(matches!(
            InputPacket::parse(&oversized),
            Err(ProtocolError::PayloadTooLarge(16385))
        ));

        // TerminalResize
        let resize = vec![0x15, 0x78, 0x00, 0x28, 0x00]; // 120x40
        assert_eq!(
            InputPacket::parse(&resize).unwrap(),
            InputPacket::TerminalResize { cols: 120, rows: 40 }
        );

        // TerminalStop
        assert_eq!(InputPacket::parse(&[0x16]).unwrap(), InputPacket::TerminalStop);
    }
}
