package com.ssd.agenda_SSD_back.enums;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonValue;

public enum MeetingRoom {
    APOIO("APOIO", true),
    CIEGES("CIEGES", true),
    // SALA WEB é uma sala física equipada para videochamada — ocupa horário
    // como as demais. Não confundir com ONLINE.
    SALA_WEB("SALA WEB", true),
    // Reunião feita pela internet, cada participante do próprio lugar. Não é
    // uma sala: fica neste enum só porque "meetingRoom" é o campo de local da
    // reunião (coluna NOT NULL, gravada como texto pelo MeetingRoomConverter),
    // o que evita migração de banco. Não ocupa sala, então não entra na
    // checagem de conflito de horário — várias podem acontecer ao mesmo tempo.
    ONLINE("ONLINE", false);

    private final String label;
    private final boolean occupiesRoom;

    MeetingRoom(String label, boolean occupiesRoom) {
        this.label = label;
        this.occupiesRoom = occupiesRoom;
    }

    /** Se este local é uma sala física, sujeita à checagem de sobreposição de horário. */
    public boolean occupiesRoom() {
        return occupiesRoom;
    }

    // Serializa/desserializa pelo label ("SALA WEB", com espaço) em vez do
    // name() do enum (SALA_WEB) — o front já manda e espera esse formato.
    @JsonValue
    public String getLabel() {
        return label;
    }

    @JsonCreator
    public static MeetingRoom fromLabel(String label) {
        String normalized = label == null ? null : label.trim();
        for (MeetingRoom room : values()) {
            if (room.label.equalsIgnoreCase(normalized) || room.name().equalsIgnoreCase(normalized)) {
                return room;
            }
        }
        throw new IllegalArgumentException("Sala inválida: " + label);
    }
}
