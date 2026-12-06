use std::collections::HashMap;
use std::fmt;
use std::net::{IpAddr, Ipv4Addr, SocketAddr};
use std::path::PathBuf;
use std::str::FromStr;

const DEFAULT_BIND: SocketAddr = SocketAddr::new(IpAddr::V4(Ipv4Addr::UNSPECIFIED), 8080);
const DEFAULT_DATA_DIR: &str = "/data";
const DEFAULT_LOG: &str = "info";
const DEFAULT_MAX_FILE_BYTES: u64 = 1_073_741_824;
const DEFAULT_TRASH_DAYS: u64 = 30;

#[derive(Debug, Clone)]
pub struct Config {
    pub bind: SocketAddr,
    pub data_dir: PathBuf,
    pub log: String,
    pub max_file_bytes: u64,
    pub quota_bytes: Option<u64>,
    pub trash_days: u64,
    pub public_url: Option<String>,
}

#[derive(Debug, PartialEq, Eq)]
pub struct ConfigError {
    pub var: &'static str,
    pub value: String,
    pub reason: &'static str,
}

impl fmt::Display for ConfigError {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        write!(f, "invalid {}={:?}: {}", self.var, self.value, self.reason)
    }
}

impl std::error::Error for ConfigError {}

impl Config {
    pub fn from_env() -> Result<Self, ConfigError> {
        Self::from_vars(std::env::vars())
    }

    pub fn from_vars<I>(vars: I) -> Result<Self, ConfigError>
    where
        I: IntoIterator<Item = (String, String)>,
    {
        let vars: HashMap<String, String> = vars.into_iter().collect();

        Ok(Self {
            bind: parse_or_default(&vars, "LETHE_BIND", DEFAULT_BIND)?,
            data_dir: PathBuf::from(
                vars.get("LETHE_DATA_DIR")
                    .map(String::as_str)
                    .unwrap_or(DEFAULT_DATA_DIR),
            ),
            log: vars
                .get("LETHE_LOG")
                .cloned()
                .unwrap_or_else(|| DEFAULT_LOG.to_string()),
            max_file_bytes: parse_or_default(
                &vars,
                "LETHE_MAX_FILE_BYTES",
                DEFAULT_MAX_FILE_BYTES,
            )?,
            quota_bytes: parse_optional(&vars, "LETHE_QUOTA_BYTES")?,
            trash_days: parse_or_default(&vars, "LETHE_TRASH_DAYS", DEFAULT_TRASH_DAYS)?,
            public_url: vars
                .get("LETHE_PUBLIC_URL")
                .filter(|s| !s.is_empty())
                .cloned(),
        })
    }
}

fn parse_or_default<T>(
    vars: &HashMap<String, String>,
    var: &'static str,
    default: T,
) -> Result<T, ConfigError>
where
    T: FromStr,
{
    match vars.get(var) {
        Some(value) => value.parse().map_err(|_| ConfigError {
            var,
            value: value.clone(),
            reason: "invalid value",
        }),
        None => Ok(default),
    }
}

fn parse_optional<T>(
    vars: &HashMap<String, String>,
    var: &'static str,
) -> Result<Option<T>, ConfigError>
where
    T: FromStr,
{
    vars.get(var)
        .filter(|value| !value.is_empty())
        .map(|value| {
            value.parse().map_err(|_| ConfigError {
                var,
                value: value.clone(),
                reason: "invalid value",
            })
        })
        .transpose()
}
