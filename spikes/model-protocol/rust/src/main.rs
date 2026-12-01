//! A trivial model speaking each protocol the spike compares, with the same CLI as the Lean
//! model: `model-bench <order|trades> <json|cbor|proto|sbe|floor> [bench N]`.

use std::io::{BufRead, BufReader, BufWriter, Read, Write};
use std::time::Instant;

use serde::{Deserialize, Serialize};

#[derive(Deserialize)]
struct Order {
    position: u64,
    reserved: u64,
    quantity: u64,
    limit: u64,
}

#[derive(Deserialize)]
struct Trades {
    start: u64,
    trades: Vec<u64>,
}

#[derive(Serialize)]
struct Said<'a, T> {
    outcome: &'a str,
    answer: T,
}

#[derive(Clone, PartialEq, prost::Message)]
struct OrderMessage {
    #[prost(sint64, tag = "1")]
    position: i64,
    #[prost(sint64, tag = "2")]
    reserved: i64,
    #[prost(sint64, tag = "3")]
    quantity: i64,
    #[prost(sint64, tag = "4")]
    limit: i64,
}

#[derive(Clone, PartialEq, prost::Message)]
struct AskOrder {
    #[prost(message, optional, tag = "1")]
    order: Option<OrderMessage>,
}

#[derive(Clone, PartialEq, prost::Message)]
struct TradesMessage {
    #[prost(sint64, tag = "1")]
    start: i64,
    #[prost(sint64, repeated, tag = "2")]
    trades: Vec<i64>,
}

#[derive(Clone, PartialEq, prost::Message)]
struct AskTrades {
    #[prost(message, optional, tag = "1")]
    trades: Option<TradesMessage>,
}

#[derive(Clone, PartialEq, prost::Message)]
struct AnswerBool {
    #[prost(uint32, tag = "1")]
    outcome: u32,
    #[prost(bool, tag = "2")]
    answer: bool,
}

#[derive(Clone, PartialEq, prost::Message)]
struct AnswerInt {
    #[prost(uint32, tag = "1")]
    outcome: u32,
    #[prost(sint64, tag = "2")]
    answer: i64,
}

const ORDER_OUTCOMES: [&str; 3] = ["fits", "fills", "breach"];
const TRADE_OUTCOMES: [&str; 2] = ["flat", "moved"];

/// The desk's decision: the outcome's place in the list, and whether the order is approved.
fn decide(order: &Order) -> (usize, bool) {
    let held = order.position + order.reserved + order.quantity;
    if held > order.limit {
        (2, false)
    } else if held == order.limit {
        (1, true)
    } else {
        (0, true)
    }
}

fn follow(trades: &Trades) -> (usize, u64) {
    let position = trades.trades.iter().fold(trades.start, |sum, trade| sum + trade);
    (usize::from(!trades.trades.is_empty()), position)
}

fn json(order: bool, line: &str) -> String {
    if order {
        let (values,): (Order,) = serde_json::from_str(line).expect("an order");
        let (outcome, answer) = decide(&values);
        serde_json::to_string(&Said { outcome: ORDER_OUTCOMES[outcome], answer }).unwrap()
    } else {
        let (values,): (Trades,) = serde_json::from_str(line).expect("trades");
        let (outcome, answer) = follow(&values);
        serde_json::to_string(&Said { outcome: TRADE_OUTCOMES[outcome], answer }).unwrap()
    }
}

fn cbor(order: bool, body: &[u8]) -> Vec<u8> {
    let mut out = Vec::with_capacity(48);
    if order {
        let (values,): (Order,) = ciborium::from_reader(body).expect("an order");
        let (outcome, answer) = decide(&values);
        ciborium::into_writer(&Said { outcome: ORDER_OUTCOMES[outcome], answer }, &mut out).unwrap();
    } else {
        let (values,): (Trades,) = ciborium::from_reader(body).expect("trades");
        let (outcome, answer) = follow(&values);
        ciborium::into_writer(&Said { outcome: TRADE_OUTCOMES[outcome], answer }, &mut out).unwrap();
    }
    out
}

fn proto(order: bool, body: &[u8]) -> Vec<u8> {
    use prost::Message;
    if order {
        let ask = AskOrder::decode(body).expect("an order");
        let message = ask.order.unwrap_or_default();
        let values = Order {
            position: message.position as u64,
            reserved: message.reserved as u64,
            quantity: message.quantity as u64,
            limit: message.limit as u64,
        };
        let (outcome, answer) = decide(&values);
        AnswerBool { outcome: outcome as u32, answer }.encode_to_vec()
    } else {
        let ask = AskTrades::decode(body).expect("trades");
        let message = ask.trades.unwrap_or_default();
        let values = Trades {
            start: message.start as u64,
            trades: message.trades.iter().map(|&trade| trade as u64).collect(),
        };
        let (outcome, answer) = follow(&values);
        AnswerInt { outcome: outcome as u32, answer: answer as i64 }.encode_to_vec()
    }
}

fn u16_at(body: &[u8], at: usize) -> usize {
    u16::from_le_bytes([body[at], body[at + 1]]) as usize
}

fn u64_at(body: &[u8], at: usize) -> u64 {
    u64::from_le_bytes(body[at..at + 8].try_into().unwrap())
}

fn header(block_length: u16, template: u16) -> Vec<u8> {
    let mut out = Vec::with_capacity(24);
    for field in [block_length, template, 1, 0] {
        out.extend_from_slice(&field.to_le_bytes());
    }
    out
}

fn sbe(order: bool, body: &[u8]) -> Vec<u8> {
    if order {
        assert_eq!(u16_at(body, 2), 1, "template 1, an order");
        let values = Order {
            position: u64_at(body, 8),
            reserved: u64_at(body, 16),
            quantity: u64_at(body, 24),
            limit: u64_at(body, 32),
        };
        let (outcome, answer) = decide(&values);
        let mut out = header(2, 3);
        out.extend_from_slice(&[outcome as u8, answer as u8]);
        out
    } else {
        assert_eq!(u16_at(body, 2), 2, "template 2, trades");
        let group = 8 + u16_at(body, 0);
        let (entry, count) = (u16_at(body, group), u16_at(body, group + 2));
        let trades = (0..count).map(|k| u64_at(body, group + 4 + k * entry)).collect();
        let (outcome, answer) = follow(&Trades { start: u64_at(body, 8), trades });
        let mut out = header(9, 4);
        out.push(outcome as u8);
        out.extend_from_slice(&answer.to_le_bytes());
        out
    }
}

fn respond(order: bool, format: &str, body: &[u8]) -> Vec<u8> {
    match format {
        "cbor" => cbor(order, body),
        "proto" => proto(order, body),
        "sbe" => sbe(order, body),
        "floor" => vec![0, 1],
        other => panic!("{other} isn't a binary protocol"),
    }
}

fn read_frame(input: &mut impl Read) -> Option<Vec<u8>> {
    let mut length = [0u8; 4];
    input.read_exact(&mut length).ok()?;
    let mut body = vec![0u8; u32::from_le_bytes(length) as usize];
    input.read_exact(&mut body).ok()?;
    Some(body)
}

fn hello(order: bool, protocol: &str) -> String {
    let outcomes: Vec<_> = if order { &ORDER_OUTCOMES[..] } else { &TRADE_OUTCOMES[..] }
        .iter()
        .map(|name| serde_json::json!({"name": name, "about": format!("the {name} case")}))
        .collect();
    serde_json::json!({"model": "Rust.desk", "protocol": protocol, "outcomes": outcomes}).to_string()
}

fn bench(order: bool, format: &str, calls: usize) {
    let mut stdin = std::io::stdin().lock();
    let mut checksum = 0usize;
    let started;
    if format == "json" {
        let lines: Vec<String> = stdin.lines().map(Result::unwrap).collect();
        started = Instant::now();
        for i in 0..calls {
            checksum += json(order, &lines[i % lines.len()]).len();
        }
    } else {
        let mut frames = Vec::new();
        while let Some(body) = read_frame(&mut stdin) {
            frames.push(body);
        }
        started = Instant::now();
        for i in 0..calls {
            checksum += respond(order, format, &frames[i % frames.len()]).len();
        }
    }
    let took = started.elapsed().as_nanos() as usize;
    println!("{{\"nsPerCall\":{},\"calls\":{calls},\"checksum\":{checksum}}}", took / calls);
}

fn main() {
    let arguments: Vec<String> = std::env::args().collect();
    let order = arguments[1] == "order";
    let format = arguments[2].as_str();
    if arguments.get(3).map(String::as_str) == Some("bench") {
        bench(order, format, arguments[4].parse().unwrap());
        return;
    }
    let stdout = std::io::stdout();
    let mut out = BufWriter::new(stdout.lock());
    writeln!(out, "{}", hello(order, format)).unwrap();
    out.flush().unwrap();
    let mut input = BufReader::new(std::io::stdin().lock());
    if format == "json" {
        let mut line = String::new();
        while input.read_line(&mut line).unwrap() > 0 {
            writeln!(out, "{}", json(order, line.trim_end())).unwrap();
            out.flush().unwrap();
            line.clear();
        }
    } else {
        while let Some(body) = read_frame(&mut input) {
            let reply = respond(order, format, &body);
            out.write_all(&(reply.len() as u32).to_le_bytes()).unwrap();
            out.write_all(&reply).unwrap();
            out.flush().unwrap();
        }
    }
}
