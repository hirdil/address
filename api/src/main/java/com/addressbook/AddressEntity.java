package com.addressbook;

import jakarta.persistence.*;

@Entity
@Table(name="addresses")
class AddressEntity {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY)
    Long id;
    String name;
    String zip;
    String city;
    String street;
    String kind;

    protected AddressEntity() {}

    void apply(Input input) {
        name=input.name();
        zip=input.zip();
        city=input.city();
        street=input.street();
        kind=input.kind();
    }

    Address view() {
        return new Address(id,name,zip,city,street,kind);
    }
}
