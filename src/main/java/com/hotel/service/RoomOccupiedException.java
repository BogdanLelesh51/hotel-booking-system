package com.hotel.service;

public class RoomOccupiedException extends IllegalStateException {

    public RoomOccupiedException() {
        super("Room is already booked for these dates");
    }
}
