import * as THREE from "./libs/three.module.js";

// Scene
const scene = new THREE.Scene();

scene.background = new THREE.Color(0x101828);
scene.fog = new THREE.Fog(0x101828, 20, 65);

// Camera
const camera = new THREE.PerspectiveCamera(
    75,
    innerWidth / innerHeight,
    0.1,
    100
);

camera.position.set(0, 1.7, 12);
camera.rotation.order = "YXZ";

// Renderer
const renderer = new THREE.WebGLRenderer({
    antialias: false,
    powerPreference: "high-performance"
});

renderer.setPixelRatio(1);
renderer.setSize(innerWidth, innerHeight);

document.getElementById("game")
    .appendChild(renderer.domElement);

// Lighting
scene.add(
    new THREE.HemisphereLight(
        0x99bbff,
        0x303030,
        2
    )
);

const sun = new THREE.DirectionalLight(
    0xffffff, 2
);

sun.position.set(10, 20, 10);
scene.add(sun);

// Generate an offline floor texture
const textureCanvas = document.createElement("canvas");

textureCanvas.width = 256;
textureCanvas.height = 256;

const ctx = textureCanvas.getContext("2d");

ctx.fillStyle = "#263342";
ctx.fillRect(0, 0, 256, 256);

ctx.strokeStyle = "#526779";
ctx.lineWidth = 3;

ctx.strokeRect(0, 0, 256, 256);

const floorTexture = new THREE.CanvasTexture(
    textureCanvas
);

floorTexture.colorSpace = THREE.SRGBColorSpace;

floorTexture.wrapS = THREE.RepeatWrapping;
floorTexture.wrapT = THREE.RepeatWrapping;

floorTexture.repeat.set(30, 30);

// Ground
const ground = new THREE.Mesh(
    new THREE.PlaneGeometry(60, 60),
    new THREE.MeshStandardMaterial({
        map: floorTexture,
        roughness: 0.9
    })
);

ground.rotation.x = -Math.PI / 2;
scene.add(ground);

// Materials
const wallMaterial = new THREE.MeshStandardMaterial({
    color: 0x34495e,
    roughness: 0.8
});

const crateMaterial = new THREE.MeshStandardMaterial({
    color: 0x566779,
    roughness: 0.7
});

const neonMaterial = new THREE.MeshBasicMaterial({
    color: 0x00d4ff
});

const obstacles = [];

// Reusable box creation function
function createBox(x, y, z, w, h, d, material) {

    const mesh = new THREE.Mesh(
        new THREE.BoxGeometry(w, h, d),
        material
    );

    mesh.position.set(x, y, z);

    scene.add(mesh);

    return mesh;
}

// Arena boundary walls
obstacles.push(
    createBox(0, 2.5, -30, 60, 5, 1, wallMaterial),
    createBox(0, 2.5, 30, 60, 5, 1, wallMaterial),
    createBox(-30, 2.5, 0, 1, 5, 60, wallMaterial),
    createBox(30, 2.5, 0, 1, 5, 60, wallMaterial)
);

// Arena obstacles
for (let i = 0; i < 24; i++) {

    const x = (Math.random() - 0.5) * 45;
    const z = (Math.random() - 0.5) * 45;

    // Keep the player spawn area clear
    if (Math.hypot(x, z - 12) < 5) {
        continue;
    }

    const height = 1 + Math.random() * 3;

    const crate = createBox(
        x,
        height / 2,
        z,
        2,
        height,
        2,
        crateMaterial
    );

    obstacles.push(crate);

    // Neon decoration
    createBox(
        x,
        height + 0.05,
        z,
        2.05,
        0.1,
        2.05,
        neonMaterial
    );
}

// Temporary enemy models
const enemyMaterial = new THREE.MeshStandardMaterial({
    color: 0x778899
});

const eyeMaterial = new THREE.MeshBasicMaterial({
    color: 0xff2233
});

function createRobot(x, z) {

    const robot = new THREE.Group();

    const body = new THREE.Mesh(
        new THREE.BoxGeometry(0.8, 1, 0.5),
        enemyMaterial
    );

    body.position.y = 1;

    const head = new THREE.Mesh(
        new THREE.BoxGeometry(0.55, 0.45, 0.45),
        enemyMaterial
    );

    head.position.y = 1.75;

    const eye = new THREE.Mesh(
        new THREE.BoxGeometry(0.4, 0.08, 0.02),
        eyeMaterial
    );

    eye.position.set(0, 1.78, 0.24);

    robot.add(body, head, eye);

    robot.position.set(x, 0, z);

    scene.add(robot);

    return robot;
}

const enemies = [
    createRobot(-3, -5),
    createRobot(3, -8),
    createRobot(0, -14)
];
// =============================
// PLAYER MOVEMENT
// =============================

const movement = {
    x: 0,
    y: 0
};

const playerSpeed = 5;
const playerRadius = 0.4;

let yaw = 0;
let pitch = 0;

// Precalculate obstacle boundaries
const collisionBoxes = obstacles.map(obstacle => {
    return new THREE.Box3().setFromObject(obstacle);
});

function canMove(x, z) {

    for (const box of collisionBoxes) {

        if (
            x + playerRadius > box.min.x &&
            x - playerRadius < box.max.x &&
            z + playerRadius > box.min.z &&
            z - playerRadius < box.max.z
        ) {
            return false;
        }
    }

    return true;
}

function updatePlayer(delta) {

    const forward = -movement.y;
    const strafe = movement.x;

    const dx = (
        strafe * Math.cos(yaw) -
        forward * Math.sin(yaw)
    ) * playerSpeed * delta;

    const dz = (
        -strafe * Math.sin(yaw) -
        forward * Math.cos(yaw)
    ) * playerSpeed * delta;

    const nextX = camera.position.x + dx;
    const nextZ = camera.position.z + dz;

    // Independent axis collision allows wall sliding
    if (canMove(nextX, camera.position.z)) {
        camera.position.x = nextX;
    }

    if (canMove(camera.position.x, nextZ)) {
        camera.position.z = nextZ;
    }

    camera.rotation.set(pitch, yaw, 0, "YXZ");
}
// =============================
// VIRTUAL JOYSTICK
// =============================

const joystick = document.getElementById("joystick");

const knob = document.getElementById("joystick-knob");

let joystickPointer = null;

function updateJoystick(event) {

    const rect = joystick.getBoundingClientRect();

    let x = event.clientX - rect.left - rect.width / 2;
    let y = event.clientY - rect.top - rect.height / 2;

    const radius = 35;
    const distance = Math.hypot(x, y);

    if (distance > radius) {
        x = x / distance * radius;
        y = y / distance * radius;
    }

    movement.x = x / radius;
    movement.y = y / radius;

    knob.style.transform =
        `translate(${x}px, ${y}px)`;
}

joystick.addEventListener("pointerdown", event => {

    if (!running || joystickPointer !== null) return;

    joystickPointer = event.pointerId;

    joystick.setPointerCapture(event.pointerId);

    updateJoystick(event);
});

joystick.addEventListener("pointermove", event => {

    if (event.pointerId !== joystickPointer) return;

    updateJoystick(event);
});

function resetJoystick(event) {

    if (event.pointerId !== joystickPointer) return;

    joystickPointer = null;

    movement.x = 0;
    movement.y = 0;

    knob.style.transform = "translate(0px, 0px)";
}

joystick.addEventListener("pointerup", resetJoystick);
joystick.addEventListener("pointercancel", resetJoystick);
joystick.addEventListener("lostpointercapture", resetJoystick);
// =============================
// TOUCH CAMERA CONTROLS
// =============================

const lookArea = document.getElementById("look-area");

let lookPointer = null;
let lastTouchX = 0;
let lastTouchY = 0;

const sensitivity = 0.004;

lookArea.addEventListener("pointerdown", event => {

    if (!running || lookPointer !== null) return;

    lookPointer = event.pointerId;

    lastTouchX = event.clientX;
    lastTouchY = event.clientY;

    lookArea.setPointerCapture(event.pointerId);
});

lookArea.addEventListener("pointermove", event => {

    if (event.pointerId !== lookPointer) return;

    const dx = event.clientX - lastTouchX;
    const dy = event.clientY - lastTouchY;

    yaw -= dx * sensitivity;
    pitch -= dy * sensitivity;

    pitch = THREE.MathUtils.clamp(
        pitch,
        -Math.PI / 2 + 0.05,
        Math.PI / 2 - 0.05
    );

    lastTouchX = event.clientX;
    lastTouchY = event.clientY;
});

function resetLook(event) {

    if (event.pointerId === lookPointer) {
        lookPointer = null;
    }
}

lookArea.addEventListener("pointerup", resetLook);
lookArea.addEventListener("pointercancel", resetLook);
lookArea.addEventListener("lostpointercapture", resetLook);
// Start screen
let running = false;

document.getElementById("start").onclick = () => {

    document.getElementById("menu").style.display =
        "none";

    running = true;
};

// FPS monitoring
let frames = 0;
let lastReport = performance.now();

let previousTime = performance.now();

// Render loop
function animate(now) {

    requestAnimationFrame(animate);

    const delta = Math.min(
        (now - previousTime) / 1000,
        0.05
    );

    previousTime = now;

    if (running) {

        updatePlayer(delta);

        enemies.forEach(enemy => {

            enemy.lookAt(
                camera.position.x,
                0,
                camera.position.z
            );

        });
    }

    renderer.render(scene, camera);

    frames++;

    if (now - lastReport >= 1000) {

        const fps =
            frames * 1000 / (now - lastReport);

        document.getElementById("fps").textContent =
            "FPS: " + fps.toFixed(1);

        frames = 0;
        lastReport = now;
    }
}

requestAnimationFrame(animate);

// Screen resize
window.addEventListener("resize", () => {

    camera.aspect = innerWidth / innerHeight;

    camera.updateProjectionMatrix();

    renderer.setSize(innerWidth, innerHeight);
});