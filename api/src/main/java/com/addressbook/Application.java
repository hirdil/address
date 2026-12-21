package com.addressbook;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.net.URI;
import java.util.List;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.http.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@SpringBootApplication
public class Application {
    public static void main(String[] args) {
        SpringApplication.run(Application.class, args);
    }
}

record Address(long id, String name, String zip, String city, String street, String kind) {}

record Input(
    @NotBlank @Size(max=120) String name,
    @NotBlank @Pattern(regexp="[A-Za-z0-9][A-Za-z0-9 -]{0,19}") String zip,
    @NotBlank @Size(max=100) String city,
    @NotBlank @Size(max=180) String street,
    @NotNull @Pattern(regexp="Permanent|Temporary") String kind
) {}

@RestController
@RequestMapping("/api/addresses")
class Addresses {
    private final AddressRepository addresses;

    Addresses(AddressRepository addresses) {
        this.addresses=addresses;
    }

    private AddressEntity require(long id) {
        return addresses.findById(id).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @GetMapping
    @Transactional(readOnly=true)
    List<Address> list(@RequestParam(defaultValue="") String q) {
        return addresses.search(q.strip()).stream().map(AddressEntity::view).toList();
    }

    @GetMapping("/{id}")
    Address get(@PathVariable long id) {
        return require(id).view();
    }

    @PostMapping
    @Transactional
    ResponseEntity<Address> add(@Valid @RequestBody Input input) {
        var entity=new AddressEntity();
        entity.apply(input);
        Address item=addresses.save(entity).view();
        return ResponseEntity.created(URI.create("/api/addresses/" + item.id())).body(item);
    }

    @PutMapping("/{id}")
    @Transactional
    Address edit(@PathVariable long id, @Valid @RequestBody Input input) {
        var entity=require(id);
        entity.apply(input);
        return entity.view();
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    void delete(@PathVariable long id) {
        addresses.delete(require(id));
    }
}
