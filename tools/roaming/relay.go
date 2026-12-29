// Only for a disposable local Sunshine test host. The TCP leg runs over
// adb reverse, preserving UDP message boundaries, not timing or packet loss.
// The host applies a timed, bidirectional drop to all three stream ports.
package main

import (
	"encoding/binary"
	"fmt"
	"io"
	"net"
	"os"
	"strconv"
	"sync"
	"sync/atomic"
	"time"
)

const (
	firstPort = 29098
	lastPort  = 29100
	bridge    = "127.0.0.1:29975"
	commands  = "127.0.0.1:29976"
)

var started = time.Now()
var pausedUntil atomic.Int64

// Advancing the generation retires only existing UDP associations. A new
// transport can use the same test host without reviving stale connections.
var generation atomic.Uint64

// Drop only the old client's outbound control packets. Video, audio and
// inbound control keep flowing until the server times out that peer.
var uplinkGeneration atomic.Uint64

func main() {
	if len(os.Args) != 2 || (os.Args[1] != "host" && os.Args[1] != "device") {
		fmt.Fprintln(os.Stderr, "usage: relay host|device")
		os.Exit(2)
	}
	if os.Args[1] == "device" {
		for p := firstPort; p <= lastPort; p++ {
			go relayPort(p)
		}
		select {}
	}
	listener, err := net.Listen("tcp4", bridge)
	if err != nil {
		panic(err)
	}
	defer listener.Close()
	control, err := net.Listen("tcp4", commands)
	if err != nil {
		panic(err)
	}
	defer control.Close()
	go processCommands(control)
	fmt.Println("ready")
	for {
		conn, err := listener.Accept()
		if err != nil {
			return
		}
		go serve(conn)
	}
}

func processCommands(listener net.Listener) {
	for {
		conn, err := listener.Accept()
		if err != nil {
			return
		}
		conn.SetDeadline(time.Now().Add(2 * time.Second))
		var command string
		if _, err := fmt.Fscan(io.LimitReader(conn, 16), &command); err == nil {
			if command == "retire" {
				generation.Add(1)
				fmt.Fprintln(conn, "OK")
			} else if command == "lose-uplink" {
				uplinkGeneration.Add(1)
				fmt.Fprintln(conn, "OK")
			} else if ms, err := strconv.ParseInt(command, 10, 64); err == nil && ms >= 0 && ms <= 30000 {
				pausedUntil.Store(time.Since(started).Milliseconds() + ms)
				fmt.Fprintln(conn, "OK")
			}
		}
		conn.Close()
	}
}

func paused() bool {
	return pausedUntil.Load() > time.Since(started).Milliseconds()
}

// Device and host exchange big-endian uint16 lengths followed by one datagram.
func sendFrame(out net.Conn, buf []byte, n int) error {
	binary.BigEndian.PutUint16(buf, uint16(n))
	out.SetWriteDeadline(time.Now().Add(5 * time.Second))
	_, err := out.Write(buf[:2+n])
	return err
}

func forward(out net.Conn, udp net.Conn, epoch uint64) {
	defer out.Close()
	buf := make([]byte, 65537)
	for {
		n, err := udp.Read(buf[2:])
		if err != nil {
			return
		}
		if generation.Load() == epoch && !paused() && sendFrame(out, buf, n) != nil {
			return
		}
	}
}

func receive(conn net.Conn, send func([]byte) error) {
	defer conn.Close()
	buf := make([]byte, 65535)
	for {
		conn.SetReadDeadline(time.Now().Add(60 * time.Second))
		if _, err := io.ReadFull(conn, buf[:2]); err != nil {
			return
		}
		n := binary.BigEndian.Uint16(buf)
		if _, err := io.ReadFull(conn, buf[:n]); err != nil {
			return
		}
		if !paused() && send(buf[:n]) != nil {
			return
		}
	}
}

func serve(conn net.Conn) {
	defer conn.Close()
	conn.SetReadDeadline(time.Now().Add(3 * time.Second))
	var header [2]byte
	if _, err := io.ReadFull(conn, header[:]); err != nil {
		return
	}
	port := int(binary.BigEndian.Uint16(header[:]))
	if port < firstPort || port > lastPort {
		return
	}
	udp, err := net.Dial("udp4", "127.0.0.1:"+strconv.Itoa(port))
	if err != nil {
		return
	}
	defer udp.Close()
	epoch := generation.Load()
	uplinkEpoch := uplinkGeneration.Load()
	go forward(conn, udp, epoch)
	receive(conn, func(data []byte) error {
		if generation.Load() != epoch || (port == firstPort+1 && uplinkGeneration.Load() != uplinkEpoch) {
			return nil
		}
		_, err := udp.Write(data)
		return err
	})
}

func relayPort(port int) {
	udp, err := net.ListenUDP("udp4", &net.UDPAddr{IP: net.IPv4(127, 0, 0, 1), Port: port})
	if err != nil {
		panic(err)
	}
	defer udp.Close()
	// A replacement session can bind a different local source port.
	var clients sync.Map
	buf := make([]byte, 65537)
	for {
		n, addr, err := udp.ReadFromUDP(buf[2:])
		if err != nil {
			return
		}
		value, ok := clients.Load(addr.Port)
		if !ok {
			conn, err := net.DialTimeout("tcp4", bridge, 2*time.Second)
			if err != nil {
				continue
			}
			var header [2]byte
			binary.BigEndian.PutUint16(header[:], uint16(port))
			if _, err := conn.Write(header[:]); err != nil {
				conn.Close()
				continue
			}
			clients.Store(addr.Port, conn)
			value = conn
			go func() {
				receive(conn, func(data []byte) error { _, err := udp.WriteToUDP(data, addr); return err })
				clients.CompareAndDelete(addr.Port, conn)
			}()
		}
		conn := value.(net.Conn)
		if sendFrame(conn, buf, n) != nil {
			conn.Close()
			clients.CompareAndDelete(addr.Port, conn)
		}
	}
}
